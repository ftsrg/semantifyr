/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauses
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.Kind
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.PatternType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralReal
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralString
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import hu.bme.mit.semantifyr.oxsts.model.oxsts.UnaryOp
import org.eclipse.xtext.EcoreUtil2
import tools.refinery.logic.Constraint
import tools.refinery.logic.dnf.AnyQuery
import tools.refinery.logic.dnf.Dnf
import tools.refinery.logic.dnf.FunctionalQuery
import tools.refinery.logic.dnf.Query
import tools.refinery.logic.dnf.RelationalQuery
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.literal.Literals
import tools.refinery.logic.term.Aggregator
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.term.DataVariable
import tools.refinery.logic.term.ExtremeValueAggregator
import tools.refinery.logic.term.NodeVariable
import tools.refinery.logic.term.ParameterDirection
import tools.refinery.logic.term.Term
import tools.refinery.logic.term.Variable
import tools.refinery.logic.term.comparable.EqTerm
import tools.refinery.logic.term.comparable.GreaterEqTerm
import tools.refinery.logic.term.comparable.GreaterTerm
import tools.refinery.logic.term.comparable.LessEqTerm
import tools.refinery.logic.term.comparable.LessTerm
import tools.refinery.logic.term.comparable.NotEqTerm
import tools.refinery.logic.term.real.RealTerms
import tools.refinery.store.query.view.FunctionView
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.representation.AnySymbol
import tools.refinery.store.representation.Symbol
import java.math.BigInteger

class PatternTranslator(
    private val symbols: InstanceModelSymbols,
    private val patternTypes: PatternTypes,
    private val patternClauses: PatternClauses,
) {

    class DivisionCheck(
        val division: PatternArithmetic,
        val query: RelationalQuery,
    )

    // a request is a node of its pattern's request symbol, each input a value of that node
    class RequestSymbols(
        val request: KeyOnlyView<Boolean>,
        val inputs: Map<String, FunctionView<Any>>,
    )

    class Enumeration(
        val parameters: List<PatternTypes.Parameter>,
        val nodeQuery: RelationalQuery?,
        val rowQuery: FunctionalQuery<PatternRows>?,
        val request: RequestSymbols?,
    )

    private class TypedTerm(
        val term: Term<*>,
        val kind: Kind,
    )

    private class DivisionSite(
        val division: PatternArithmetic,
        val checkLiterals: List<Literal>,
    )

    private class IllTypedVariant : RuntimeException()

    private val dnfs = LinkedHashMap<PatternDefinition, Dnf>()
    private val inProgress = mutableSetOf<PatternDefinition>()
    private val closures = LinkedHashMap<Constraint, RelationalQuery>()
    private val divisionClauses = LinkedHashMap<PatternArithmetic, MutableList<List<Literal>>>()
    private val requests = LinkedHashMap<PatternDefinition, RequestSymbols>()
    private val enumerations = LinkedHashMap<PatternDefinition, Enumeration>()
    private var helperIndex = 0

    // read once every definition is translated, so the queries registered are the queries read
    val divisionChecks: List<DivisionCheck> by lazy {
        divisionClauses.map { (division, clauses) ->
            val builder = Query.builder("division#${helperIndex++}")
            for (clause in clauses) {
                builder.clause(clause)
            }
            DivisionCheck(division, builder.build())
        }
    }

    val queries: List<AnyQuery>
        get() = enumerations.values.flatMap {
            listOfNotNull(it.nodeQuery, it.rowQuery)
        } + closures.values + divisionChecks.map {
            it.query
        }

    val requestSymbols: List<AnySymbol>
        get() = requests.values.flatMap { request ->
            listOf(request.request.symbol) + request.inputs.values.map {
                it.symbol
            }
        }

    // a pattern with inputs reads them from its request nodes, so a new input is a change to the model
    fun enumerate(definition: PatternDefinition): Enumeration {
        return enumerations.getOrPut(definition) {
            val inputs = patternClauses.inputsOf(definition)
            val parameters = patternTypes.parametersOf(definition).filter {
                it.name() !in inputs
            }
            val variables = patternTypes.parametersOf(definition).associate {
                it.name() to variableOfType(it.name(), it.type())
            }
            val outputs = parameters.map {
                variables.getValue(it.name())
            }
            val request = if (inputs.isEmpty()) {
                null
            } else {
                requestOf(definition)
            }
            val dnf = if (request == null) {
                dnfOf(definition)
            } else {
                val requestVariable = Variable.of("request")
                Dnf.builder("${nameOf(definition)}#requested")
                    .parameters(listOf(requestVariable) + outputs)
                    .clause(requestLiterals(request, requestVariable, variables) + dnfOf(definition).call(CallPolarity.POSITIVE, variables.values.toList()))
                    .build()
            }
            val nodesOnly = parameters.all {
                it.type().isNode
            }
            if (nodesOnly) {
                Enumeration(parameters, dnf.asRelation(), null, request)
            } else {
                Enumeration(parameters, null, rowsOf(definition, dnf), request)
            }
        }
    }

    private fun requestOf(definition: PatternDefinition): RequestSymbols {
        return requests.getOrPut(definition) {
            val inputs = patternClauses.inputsOf(definition)
            val views = LinkedHashMap<String, FunctionView<Any>>()
            for (parameter in patternTypes.parametersOf(definition)) {
                if (parameter.name() in inputs) {
                    @Suppress("UNCHECKED_CAST")
                    val valueType = InstanceModelSymbols.valueClassOf(parameter.type().kind()) as Class<Any>
                    views[parameter.name()] = FunctionView(Symbol.of("${nameOf(definition)}#request#${parameter.name()}", 1, valueType))
                }
            }
            RequestSymbols(KeyOnlyView(Symbol.of("${nameOf(definition)}#request", 1)), views)
        }
    }

    private fun requestLiterals(
        request: RequestSymbols,
        requestVariable: Variable,
        variables: Map<String, Variable>,
    ): List<Literal> {
        return listOf(request.request.call(requestVariable)) + request.inputs.map { (name, view) ->
            view.call(CallPolarity.POSITIVE, listOf(requestVariable, variables.getValue(name)))
        }
    }

    private fun rowsOf(
        definition: PatternDefinition,
        dnf: Dnf,
    ): FunctionalQuery<PatternRows> {
        val arguments = dnf.symbolicParameters.map {
            copyOf(it.variable)
        }
        val nodes = arguments.filterIsInstance<NodeVariable>()
        var row: Term<PatternRow>? = null
        for (argument in arguments) {
            if (argument is DataVariable<*>) {
                @Suppress("UNCHECKED_CAST")
                val value = argument as DataVariable<Any>
                row = if (row == null) {
                    RowStartTerm(value.type, value)
                } else {
                    RowAppendTerm(value.type, row, value)
                }
            }
        }
        val rowVariable = Variable.of("row", PatternRow::class.java)
        val rowDnf = Dnf.builder("${nameOf(definition)}#row")
            .parameters(nodes + rowVariable)
            .clause(dnf.call(CallPolarity.POSITIVE, arguments), rowVariable.assign(row!!))
            .build()
        val rows = Variable.of("rows", PatternRows::class.java)
        val aggregated = Variable.of("aggregated", PatternRow::class.java)
        return Query.builder("${nameOf(definition)}#rows")
            .parameters(nodes)
            .output(rows)
            .clause(
                rowDnf.call(CallPolarity.POSITIVE, nodes + Variable.of("present", PatternRow::class.java)),
                rows.assign(rowDnf.aggregateBy(aggregated, RowCollector, nodes + aggregated)),
            )
            .build()
    }

    fun dnfOf(definition: PatternDefinition): Dnf {
        dnfs[definition]?.let {
            return it
        }
        if (!inProgress.add(definition)) {
            error("Pattern '${nameOf(definition)}' calls itself")
        }
        val parameters = patternTypes.parametersOf(definition)
        val parameterVariables = LinkedHashMap<String, Variable>()
        for (parameter in parameters) {
            parameterVariables[parameter.name()] = variableOfType(parameter.name(), parameter.type())
        }
        val inputs = patternClauses.inputsOf(definition)
        val builder = Dnf.builder(nameOf(definition))
        for ((name, variable) in parameterVariables) {
            val direction = if (name in inputs) {
                ParameterDirection.IN
            } else {
                ParameterDirection.OUT
            }
            builder.parameter(variable, direction)
        }
        for (clause in definition.bodies) {
            for (variant in variantsOf(clause)) {
                val literals = try {
                    translateClause(definition, clause, variant, parameters, parameterVariables)
                } catch (_: IllTypedVariant) {
                    continue
                }
                builder.clause(literals)
            }
        }
        inProgress -= definition
        return builder.build().also {
            dnfs[definition] = it
        }
    }

    private fun nameOf(definition: PatternDefinition): String {
        val named = definition as NamedElement
        val owner = named.eContainer() as? ClassDeclaration ?: return named.name
        return "${owner.name}::${named.name}"
    }

    private fun variableOfType(
        name: String,
        type: PatternType,
    ): Variable {
        if (type.isNode) {
            return Variable.of(name)
        }
        return Variable.of(name, InstanceModelSymbols.valueClassOf(type.kind()))
    }

    private fun anyReadsOf(clause: Conjunction): List<PatternAtom> {
        return EcoreUtil2.getAllContentsOfType(clause, PatternAtom::class.java).filter { atom ->
            val feature = atom.symbol as? FeatureDeclaration ?: return@filter false
            if (patternTypes.valueTypeOrNull(feature)?.kind() != Kind.ANY) {
                return@filter false
            }
            val absence = (atom.eContainer() as? PatternComparison)?.let {
                PatternClauses.absenceTestOrNull(it)
            }
            if (absence != null) {
                return@filter (atom.eContainer() as PatternComparison).op == ComparisonOp.NOT_EQ
            }
            if (PatternClauses.isTerm(atom)) {
                return@filter true
            }
            !atom.isNegated && atom.arguments.size == patternTypes.holderTypes(feature).size + 1
        }
    }

    private fun variantsOf(clause: Conjunction): List<Map<PatternAtom, Kind>> {
        var variants = listOf(emptyMap<PatternAtom, Kind>())
        for (read in anyReadsOf(clause)) {
            variants = variants.flatMap { variant ->
                InstanceModelSymbols.concreteKinds.map {
                    variant + (read to it)
                }
            }
        }
        return variants
    }

    private inner class ClauseContext(
        val analysis: PatternClauses.Analysis,
        val variant: Map<PatternAtom, Kind>,
        val variables: MutableMap<String, Variable>,
    ) {

        private val variantKinds: Map<String, Kind> = buildMap {
            for ((atom, kind) in variant) {
                if (!PatternClauses.isTerm(atom) && atom.eContainer() !is PatternComparison) {
                    val name = atom.arguments.last().variable
                    if (name != PatternClauses.ANONYMOUS) {
                        val known = get(name)
                        if (known != null && known != kind) {
                            throw IllTypedVariant()
                        }
                        put(name, kind)
                    }
                }
            }
        }

        fun variableOf(
            argument: PatternVariable,
            column: PatternType?,
        ): Variable {
            val name = argument.variable
            if (name == PatternClauses.ANONYMOUS) {
                return freshOf(name, column?.kind() ?: Kind.NODE)
            }
            return variables.getOrPut(name) {
                freshOf(name, kindOf(name, column))
            }
        }

        fun kindOf(
            name: String,
            column: PatternType?,
        ): Kind {
            val kind = variantKinds[name] ?: analysis.types()[name]?.kind() ?: column?.kind() ?: Kind.NODE
            if (kind == Kind.ANY) {
                return column?.kind()?.takeIf {
                    it != Kind.ANY
                } ?: throw IllTypedVariant()
            }
            return kind
        }

        fun freshOf(
            name: String,
            kind: Kind,
        ): Variable {
            if (kind == Kind.NODE) {
                return Variable.of(name)
            }
            return Variable.of(name, InstanceModelSymbols.valueClassOf(kind))
        }

    }

    private fun translateClause(
        definition: PatternDefinition,
        clause: Conjunction,
        variant: Map<PatternAtom, Kind>,
        parameters: List<PatternTypes.Parameter>,
        parameterVariables: Map<String, Variable>,
    ): List<Literal> {
        val context = ClauseContext(patternClauses.analyze(clause), variant, LinkedHashMap(parameterVariables))
        val typeLiterals = mutableListOf<Literal>()
        for (parameter in parameters) {
            val domain = parameter.type().domain()
            if (parameter.type().isNode && domain is ClassDeclaration) {
                typeLiterals += symbols.relationViewOf(domain).call(parameterVariables.getValue(parameter.name()))
            }
        }
        val groups = mutableListOf<List<Literal>>()
        val sites = mutableListOf<Pair<Int, DivisionSite>>()
        for (literal in clause.literals) {
            val literalSites = mutableListOf<DivisionSite>()
            groups += translateLiteral(literal, context, literalSites)
            for (site in literalSites) {
                sites += groups.lastIndex to site
            }
        }
        val requestLiterals = if (patternClauses.inputsOf(definition).isEmpty()) {
            emptyList()
        } else {
            requestLiterals(requestOf(definition), Variable.of("request"), parameterVariables)
        }
        for ((index, site) in sites) {
            val others = groups.filterIndexed { groupIndex, _ ->
                groupIndex != index
            }.flatten()
            divisionClauses.getOrPut(site.division) {
                mutableListOf()
            } += requestLiterals + typeLiterals + others + site.checkLiterals
        }
        return typeLiterals + groups.flatten()
    }

    private fun translateLiteral(
        literal: PatternExpression,
        context: ClauseContext,
        sites: MutableList<DivisionSite>,
    ): List<Literal> {
        return when (literal) {
            is PatternAtom -> callsOf(literal, context)
            is PatternComparison -> translateComparison(literal, context, sites)
            else -> error("A pattern literal is a call or a comparison, not ${literal.eClass().name}")
        }
    }

    private fun argumentsOf(
        atom: PatternAtom,
        context: ClauseContext,
    ): List<Variable> {
        val columns = patternClauses.columnsOrNull(atom)
        return atom.arguments.mapIndexed { index, argument ->
            val column = columns?.getOrNull(index)
            val kind = context.variant[atom]
            if (kind != null && index == atom.arguments.lastIndex && !PatternClauses.isTerm(atom)) {
                context.variableOf(argument, PatternType(kind, null))
            } else {
                context.variableOf(argument, column)
            }
        }
    }

    // a negated read of an `any`-typed feature fails for every kind its value may hold
    private fun callsOf(
        atom: PatternAtom,
        context: ClauseContext,
    ): List<Literal> {
        val symbol = atom.symbol
        if (symbol is FeatureDeclaration &&
            atom.isNegated &&
            context.variant[atom] == null &&
            patternTypes.valueTypeOrNull(symbol)?.kind() == Kind.ANY &&
            !patternTypes.isTruthLiteral(symbol, atom.arguments.size)
        ) {
            val holder = atom.arguments.dropLast(1).mapIndexed { index, argument ->
                context.variableOf(argument, patternTypes.holderTypes(symbol)[index])
            }
            val value = atom.arguments.last()
            val kinds = if (value.variable == PatternClauses.ANONYMOUS) {
                InstanceModelSymbols.concreteKinds
            } else {
                listOf(context.kindOf(value.variable, null))
            }
            return kinds.map {
                symbols.functionViewOf(symbol, it).call(CallPolarity.NEGATIVE, holder + context.variableOf(value, PatternType(it, null)))
            }
        }
        val constraint = relationOf(atom, context)
        val arguments = argumentsOf(atom, context)
        val literal = when {
            atom.isTransitiveClosure && atom.isNegated -> transitiveClosureOf(constraint).dnf.call(CallPolarity.NEGATIVE, arguments)
            atom.isTransitiveClosure -> constraint.call(CallPolarity.TRANSITIVE, arguments)
            atom.isNegated -> constraint.call(CallPolarity.NEGATIVE, arguments)
            else -> constraint.call(CallPolarity.POSITIVE, arguments)
        }
        return listOf(literal)
    }

    private fun relationOf(
        atom: PatternAtom,
        context: ClauseContext,
    ): Constraint {
        return when (val symbol = atom.symbol) {
            is PatternDeclaration -> dnfOf(symbol)
            is ClassDeclaration -> symbols.relationViewOf(symbol)
            is FeatureDeclaration -> {
                if (symbol.bodies.isNotEmpty()) {
                    dnfOf(symbol)
                } else if (patternTypes.isTruthLiteral(symbol, atom.arguments.size)) {
                    symbols.truthViewOf(symbol)
                } else if (patternTypes.isDataFeature(symbol)) {
                    symbols.functionViewOf(symbol, context.variant[atom] ?: declaredKindOf(symbol))
                } else {
                    symbols.relationViewOf(symbol)
                }
            }
            else -> error("A pattern calls a class, a feature, or a pattern, not '${symbol.name}'")
        }
    }

    private fun declaredKindOf(feature: FeatureDeclaration): Kind {
        return patternTypes.valueTypeOrNull(feature)?.kind() ?: error("Feature '${feature.name}' holds no value a pattern reads")
    }

    private fun translateComparison(
        comparison: PatternComparison,
        context: ClauseContext,
        sites: MutableList<DivisionSite>,
    ): List<Literal> {
        val absence = PatternClauses.absenceTestOrNull(comparison)
        if (absence != null) {
            return absenceTestOf(absence, comparison.op == ComparisonOp.EQ, context)
        }
        val left = comparison.left
        val right = comparison.right
        if (left is PatternVariable && right is PatternVariable && context.kindOf(left.variable, null) == Kind.NODE) {
            val leftNode = context.variableOf(left, null) as NodeVariable
            val rightNode = context.variableOf(right, null) as NodeVariable
            return when (comparison.op) {
                ComparisonOp.EQ -> listOf(leftNode.isEquivalent(rightNode))
                ComparisonOp.NOT_EQ -> listOf(leftNode.notEquivalent(rightNode))
                else -> error("Instances are compared with '==' and '!=' only")
            }
        }
        val literals = mutableListOf<Literal>()
        val assigned = context.analysis.assignments()[comparison]
        if (assigned != null) {
            val value = if (assigned === left) {
                right
            } else {
                left
            }
            val term = translateTerm(value, context, literals, sites)
            val kind = context.kindOf(assigned.variable, PatternType(term.kind, null))

            @Suppress("UNCHECKED_CAST")
            val variable = context.variableOf(assigned, PatternType(kind, null)) as DataVariable<Any>
            @Suppress("UNCHECKED_CAST")
            literals += variable.assign(coerce(term, kind) as Term<Any>)
            return literals
        }
        val leftTerm = translateTerm(left, context, literals, sites)
        val rightTerm = translateTerm(right, context, literals, sites)
        literals += Literals.check(compare(comparison.op, leftTerm, rightTerm))
        return literals
    }

    private fun absenceTestOf(
        atom: PatternAtom,
        absent: Boolean,
        context: ClauseContext,
    ): List<Literal> {
        val feature = atom.symbol as FeatureDeclaration
        val holder = atom.arguments.mapIndexed { index, argument ->
            context.variableOf(argument, patternTypes.holderTypes(feature)[index])
        }
        val variantKind = context.variant[atom]
        val kinds = when {
            variantKind != null -> listOf(variantKind)
            declaredKindOf(feature) == Kind.ANY -> InstanceModelSymbols.concreteKinds
            else -> listOf(declaredKindOf(feature))
        }
        val polarity = if (absent) {
            CallPolarity.NEGATIVE
        } else {
            CallPolarity.POSITIVE
        }
        return kinds.map {
            symbols.functionViewOf(feature, it).call(polarity, holder + context.freshOf("value", it))
        }
    }

    private fun translateTerm(
        expression: PatternExpression,
        context: ClauseContext,
        literals: MutableList<Literal>,
        sites: MutableList<DivisionSite>,
    ): TypedTerm {
        return when (expression) {
            is PatternConstant -> constantOf(expression)
            is PatternVariable -> {
                val kind = context.kindOf(expression.variable, null)
                if (kind == Kind.NODE) {
                    error("Variable '${expression.variable}' stands for an instance, not a value")
                }
                TypedTerm(context.variableOf(expression, PatternType(kind, null)) as Term<*>, kind)
            }
            is PatternAtom -> readValue(expression, context, literals)
            is PatternUnary -> {
                val body = translateTerm(expression.body, context, literals, sites)
                if (expression.op == UnaryOp.PLUS) {
                    body
                } else {
                    negate(body)
                }
            }
            is PatternArithmetic -> translateArithmetic(expression, context, literals, sites)
            is PatternAggregation -> translateAggregation(expression, context, literals, sites)
            else -> error("A pattern term is a value, a data feature, arithmetic or an aggregation, not ${expression.eClass().name}")
        }
    }

    private fun constantOf(constant: PatternConstant): TypedTerm {
        return when (val value = constant.value) {
            is LiteralInteger -> TypedTerm(ConstantTerm(BigInteger::class.java, BigInteger.valueOf(value.value.toLong())), Kind.INT)
            is LiteralReal -> TypedTerm(ConstantTerm(Double::class.javaObjectType, value.value), Kind.REAL)
            is LiteralBoolean -> TypedTerm(ConstantTerm(Boolean::class.javaObjectType, value.isValue), Kind.BOOL)
            is LiteralString -> TypedTerm(ConstantTerm(String::class.java, value.value), Kind.STRING)
            is ElementReference -> TypedTerm(ConstantTerm(EnumLiteral::class.java, value.element as EnumLiteral), Kind.ENUM)
            else -> error("A pattern constant is a literal, not ${value.eClass().name}")
        }
    }

    private fun readValue(
        atom: PatternAtom,
        context: ClauseContext,
        literals: MutableList<Literal>,
    ): TypedTerm {
        val feature = atom.symbol as FeatureDeclaration
        val kind = context.variant[atom] ?: declaredKindOf(feature)
        val value = context.freshOf(feature.name, kind)
        val holder = atom.arguments.mapIndexed { index, argument ->
            context.variableOf(argument, patternTypes.holderTypes(feature)[index])
        }
        literals += symbols.functionViewOf(feature, kind).call(CallPolarity.POSITIVE, holder + value)
        return TypedTerm(value as Term<*>, kind)
    }

    @Suppress("UNCHECKED_CAST")
    private fun negate(term: TypedTerm): TypedTerm {
        return when (term.kind) {
            Kind.INT -> TypedTerm(IntegerNegationTerm(term.term as Term<BigInteger>), Kind.INT)
            Kind.REAL -> TypedTerm(RealNegationTerm(term.term as Term<Double>), Kind.REAL)
            else -> throw IllTypedVariant()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun translateArithmetic(
        arithmetic: PatternArithmetic,
        context: ClauseContext,
        literals: MutableList<Literal>,
        sites: MutableList<DivisionSite>,
    ): TypedTerm {
        val left = translateTerm(arithmetic.left, context, literals, sites)
        val divisorLiterals = mutableListOf<Literal>()
        val right = translateTerm(arithmetic.right, context, divisorLiterals, sites)
        literals += divisorLiterals
        if (!isNumeric(left.kind) || !isNumeric(right.kind)) {
            throw IllTypedVariant()
        }
        val result = if (left.kind == Kind.INT && right.kind == Kind.INT) {
            TypedTerm(IntegerArithmeticTerm(arithmetic.op, left.term as Term<BigInteger>, right.term as Term<BigInteger>), Kind.INT)
        } else {
            TypedTerm(RealArithmeticTerm(arithmetic.op, asReal(left), asReal(right)), Kind.REAL)
        }
        if (arithmetic.op == ArithmeticOp.DIV) {
            val zero = if (right.kind == Kind.INT) {
                TypedTerm(ConstantTerm(BigInteger::class.java, BigInteger.ZERO), Kind.INT)
            } else {
                TypedTerm(ConstantTerm(Double::class.javaObjectType, 0.0), Kind.REAL)
            }
            sites += DivisionSite(arithmetic, divisorLiterals + Literals.check(compare(ComparisonOp.EQ, right, zero)))
        }
        return result
    }

    private fun translateAggregation(
        aggregation: PatternAggregation,
        context: ClauseContext,
        literals: MutableList<Literal>,
        sites: MutableList<DivisionSite>,
    ): TypedTerm {
        val atom = aggregation.atom
        val shared = sharedNamesOf(aggregation)
        val inner = ClauseContext(context.analysis, context.variant, LinkedHashMap())
        val innerArguments = argumentsOf(atom, inner)
        val counted = relationOf(atom, inner)
        val outerOf = { variable: Variable ->
            val name = inner.variables.entries.firstOrNull {
                it.value === variable
            }?.key
            if (name != null && name in shared) {
                context.variables.getOrPut(name) {
                    variable
                }
            } else {
                copyOf(variable)
            }
        }
        if (aggregation.aggregator == PatternAggregator.COUNT) {
            return TypedTerm(CountToIntegerTerm(counted.count(innerArguments.map(outerOf))), Kind.INT)
        }
        val innerLiterals = mutableListOf<Literal>(counted.call(CallPolarity.POSITIVE, innerArguments))
        val innerSites = mutableListOf<DivisionSite>()
        val value = translateTerm(aggregation.value, inner, innerLiterals, innerSites)
        if (!isNumeric(value.kind)) {
            throw IllTypedVariant()
        }
        val innerParameters = inner.variables.values.toList()
        val outerParameters = innerParameters.map(outerOf)

        @Suppress("UNCHECKED_CAST")
        val output = Variable.of("value", InstanceModelSymbols.valueClassOf(value.kind)) as DataVariable<Any>

        @Suppress("UNCHECKED_CAST")
        val valuesDnf = Dnf.builder("${aggregation.aggregator.literal}#${helperIndex++}")
            .parameters(innerParameters + output)
            .clause(innerLiterals + output.assign(value.term as Term<Any>))
            .build()
        for (site in innerSites) {
            val check = Dnf.builder("division#${helperIndex++}")
                .parameters(innerParameters)
                .clause(innerLiterals + site.checkLiterals)
                .build()
            sites += DivisionSite(site.division, listOf(check.call(CallPolarity.POSITIVE, outerParameters)))
        }
        // the least or greatest of no value is no value: Refinery's sentinel for it is never matched
        if (aggregation.aggregator != PatternAggregator.SUM) {
            val witnesses = innerParameters.mapIndexed { index, variable ->
                if (variable.name in shared) {
                    outerParameters[index]
                } else {
                    copyOf(variable)
                }
            }
            literals += valuesDnf.call(CallPolarity.POSITIVE, witnesses + Variable.of("witness", output.type))
        }
        @Suppress("UNCHECKED_CAST")
        val aggregated = Variable.of("aggregated", InstanceModelSymbols.valueClassOf(value.kind)) as DataVariable<Any>
        val term = valuesDnf.aggregateBy(aggregated, aggregatorOf(aggregation.aggregator, value.kind), outerParameters + aggregated)
        return TypedTerm(term, value.kind)
    }

    private fun copyOf(variable: Variable): Variable {
        if (variable is DataVariable<*>) {
            return Variable.of(variable.name, variable.type)
        }
        return Variable.of(variable.name)
    }

    private fun sharedNamesOf(aggregation: PatternAggregation): Set<String> {
        val clause = EcoreUtil2.getContainerOfType(aggregation, Conjunction::class.java)
        val inside = EcoreUtil2.getAllContentsOfType(aggregation, PatternVariable::class.java).toSet()
        val definition = PatternClauses.definitionOf(aggregation)
        return EcoreUtil2.getAllContentsOfType(clause, PatternVariable::class.java).filter {
            it !in inside
        }.map {
            it.variable
        }.toSet() + patternTypes.parametersOf(definition).map {
            it.name()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun aggregatorOf(
        aggregator: PatternAggregator,
        kind: Kind,
    ): Aggregator<Any, Any> {
        val typed: Aggregator<*, *> = when (aggregator) {
            PatternAggregator.SUM -> if (kind == Kind.INT) {
                IntegerSumAggregator
            } else {
                RealTerms.REAL_SUM
            }
            PatternAggregator.MIN -> extremeOf(kind, greatest = false)
            PatternAggregator.MAX -> extremeOf(kind, greatest = true)
            PatternAggregator.COUNT -> error("A count aggregates no value")
        }
        return typed as Aggregator<Any, Any>
    }

    private fun extremeOf(
        kind: Kind,
        greatest: Boolean,
    ): Aggregator<*, *> {
        if (kind == Kind.INT) {
            val order = if (greatest) {
                Comparator.reverseOrder<BigInteger>()
            } else {
                Comparator.naturalOrder()
            }
            return ExtremeValueAggregator(BigInteger::class.java, BigInteger.ZERO, order)
        }
        return if (greatest) {
            RealTerms.REAL_MAX
        } else {
            RealTerms.REAL_MIN
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun coerce(
        term: TypedTerm,
        kind: Kind,
    ): Term<*> {
        if (term.kind == kind) {
            return term.term
        }
        if (term.kind == Kind.INT && kind == Kind.REAL) {
            return IntegerToRealTerm(term.term as Term<BigInteger>)
        }
        throw IllTypedVariant()
    }

    @Suppress("UNCHECKED_CAST")
    private fun compare(
        operator: ComparisonOp,
        left: TypedTerm,
        right: TypedTerm,
    ): Term<Boolean> {
        if (left.kind == Kind.INT && right.kind == Kind.INT) {
            return compareOrdered(operator, BigInteger::class.java, left.term as Term<BigInteger>, right.term as Term<BigInteger>)
        }
        if (isNumeric(left.kind) && isNumeric(right.kind)) {
            return compareOrdered(operator, Double::class.javaObjectType, asReal(left), asReal(right))
        }
        if (left.kind != right.kind) {
            throw IllTypedVariant()
        }
        val valueClass = InstanceModelSymbols.valueClassOf(left.kind) as Class<Any>
        return when (operator) {
            ComparisonOp.EQ -> EqTerm(valueClass, left.term as Term<Any>, right.term as Term<Any>)
            ComparisonOp.NOT_EQ -> NotEqTerm(valueClass, left.term as Term<Any>, right.term as Term<Any>)
            else -> error("Only numbers are ordered")
        }
    }

    private fun <T : Comparable<T>> compareOrdered(
        operator: ComparisonOp,
        type: Class<T>,
        left: Term<T>,
        right: Term<T>,
    ): Term<Boolean> {
        return when (operator) {
            ComparisonOp.LESS -> LessTerm(type, left, right)
            ComparisonOp.LESS_EQ -> LessEqTerm(type, left, right)
            ComparisonOp.GREATER -> GreaterTerm(type, left, right)
            ComparisonOp.GREATER_EQ -> GreaterEqTerm(type, left, right)
            ComparisonOp.EQ -> EqTerm(type, left, right)
            ComparisonOp.NOT_EQ -> NotEqTerm(type, left, right)
        }
    }

    private fun isNumeric(kind: Kind): Boolean {
        return kind == Kind.INT || kind == Kind.REAL
    }

    @Suppress("UNCHECKED_CAST")
    private fun asReal(term: TypedTerm): Term<Double> {
        if (term.kind == Kind.INT) {
            return IntegerToRealTerm(term.term as Term<BigInteger>)
        }
        return term.term as Term<Double>
    }

    private fun transitiveClosureOf(constraint: Constraint): RelationalQuery {
        return closures.getOrPut(constraint) {
            val source = Variable.of("source")
            val target = Variable.of("target")
            Query.builder("${constraint.name()}+")
                .parameters(source, target)
                .clause(constraint.call(CallPolarity.TRANSITIVE, source, target))
                .build()
        }
    }

}
