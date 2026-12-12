/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import tools.refinery.logic.dnf.Dnf
import tools.refinery.logic.dnf.Query
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.rewriter.InputParameterResolver
import tools.refinery.logic.term.DataVariable
import tools.refinery.logic.term.NodeVariable
import tools.refinery.logic.term.ParameterDirection
import tools.refinery.logic.term.Term
import tools.refinery.logic.term.Variable
import tools.refinery.store.query.view.FunctionView
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.representation.Symbol

@CompilationScoped
class PatternCompiler @Inject constructor(
    private val clauseCompilerFactory: ClauseCompiler.Factory,
    private val refinerySymbolProvider: RefinerySymbolProvider,
    private val patternTypeResolver: PatternTypeResolver,
    private val patternClauseAnalyzer: PatternClauseAnalyzer,
) {

    private val dnfs = HashMap<PatternDefinition, Dnf>()
    private val inProgress = mutableSetOf<PatternDefinition>()

    fun dnfOf(definition: PatternDefinition): Dnf {
        dnfs[definition]?.let {
            return it
        }
        check(inProgress.add(definition)) {
            "Pattern '${nameOf(definition)}' calls itself"
        }
        val dnf = compileDnf(definition)
        inProgress -= definition
        dnfs[definition] = dnf
        return dnf
    }

    private fun compileDnf(definition: PatternDefinition): Dnf {
        val parameters = patternTypeResolver.parametersOf(definition)
        val inputs = patternClauseAnalyzer.inputsOf(definition)
        val variables = LinkedHashMap<NamedElement, Variable>()
        val builder = Dnf.builder(nameOf(definition))
        for (parameter in parameters) {
            val variable = ClauseScope.freshVariable(parameter.variable().name, parameter.type().kind())
            variables[parameter.variable()] = variable
            val direction = if (parameter.variable() in inputs) {
                ParameterDirection.IN
            } else {
                ParameterDirection.OUT
            }
            builder.parameter(variable, direction)
        }
        val typeLiterals = parameters.mapNotNull {
            val domain = it.type().domain()
            if (it.type().isNode && domain is ClassDeclaration) {
                refinerySymbolProvider.classViewOf(domain).call(variables.getValue(it.variable()))
            } else {
                null
            }
        }
        for (clause in definition.bodies) {
            for (variant in patternClauseAnalyzer.variantsOf(clause)) {
                val scope = ClauseScope(variant, LinkedHashMap(variables))
                builder.clause(typeLiterals + clauseCompilerFactory.create(scope).compile(clause))
            }
        }
        return builder.build()
    }

    fun compilePattern(definition: PatternDefinition): CompiledPattern {
        val name = nameOf(definition)
        val parameters = patternTypeResolver.parametersOf(definition)
        val inputs = patternClauseAnalyzer.inputsOf(definition)
        val variables = parameters.map {
            ClauseScope.freshVariable(it.variable().name, it.type().kind())
        }
        val request = Variable.of("request")
        val selfSymbol = if (OxstsUtils.isClassMember(definition)) {
            Symbol.of("$name#self", 2)
        } else {
            null
        }
        val inputSymbols = LinkedHashMap<NamedElement, Symbol<Any>>()
        val requestLiterals = mutableListOf<Literal>()
        val outputs = mutableListOf<Variable>()
        for ((index, parameter) in parameters.withIndex()) {
            if (selfSymbol != null && index == 0) {
                requestLiterals += KeyOnlyView(selfSymbol).call(request, variables[index])
            } else if (parameter.variable() in inputs) {
                val inputSymbol = Symbol.of("$name#${parameter.variable().name}", 1, RefineryValueConverter.valueClassOf(parameter.type().kind()))
                inputSymbols[parameter.variable()] = inputSymbol
                requestLiterals += FunctionView(inputSymbol).call(CallPolarity.POSITIVE, listOf(request, variables[index]))
            } else {
                outputs += variables[index]
            }
        }
        val matched = if (requestLiterals.isEmpty()) {
            dnfOf(definition)
        } else {
            Dnf.builder("$name#request")
                .parameters(listOf(request) + outputs)
                .clause(requestLiterals + dnfOf(definition).call(CallPolarity.POSITIVE, variables))
                .build()
        }
        val nodesOnly = outputs.all {
            it is NodeVariable
        }
        val query = if (nodesOnly) {
            matched.asRelation()
        } else {
            dataRowQueryOf(name, matched)
        }
        return CompiledPattern(query, selfSymbol, inputSymbols, parameters)
    }

    private fun dataRowQueryOf(
        name: String,
        matched: Dnf,
    ): Query<DataRowSet> {
        // Refinery resolves the input parameters of a called pattern through calls only, not through the aggregation below
        val resolved = InputParameterResolver().rewrite(matched)
        val arguments = resolved.symbolicParameters.map {
            it.variable.renew()
        }
        val nodes = arguments.filterIsInstance<NodeVariable>()

        @Suppress("UNCHECKED_CAST")
        val values = arguments.filterIsInstance<DataVariable<*>>() as List<DataVariable<Any>>
        var row: Term<DataRow> = DataRowStartTerm(values.first().type, values.first())
        for (value in values.drop(1)) {
            row = DataRowAppendTerm(value.type, row, value)
        }
        val rowVariable = Variable.of("row", DataRow::class.java)
        val rowDnf = Dnf.builder("$name#row")
            .parameters(nodes + rowVariable)
            .clause(resolved.call(CallPolarity.POSITIVE, arguments), rowVariable.assign(row))
            .build()
        val rowSet = Variable.of("rows", DataRowSet::class.java)
        val aggregated = Variable.of("aggregated", DataRow::class.java)
        return Query.builder("$name#rows")
            .parameters(nodes)
            .output(rowSet)
            .clause(
                rowDnf.call(CallPolarity.POSITIVE, nodes + Variable.of("present", DataRow::class.java)),
                rowSet.assign(rowDnf.aggregateBy(aggregated, DataRowSetAggregator, nodes + aggregated)),
            )
            .build()
    }

    private fun nameOf(definition: PatternDefinition): String {
        val owner = definition.eContainer() as? ClassDeclaration ?: return definition.name
        return "${owner.name}::${definition.name}"
    }

}
