/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier.witness

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.ArraySlot
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.ArgumentTrace
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.PropertyObservation
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.TransitionCallTrace
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceNames
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RedefinableDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.verifier.ObservedParameter
import hu.bme.mit.semantifyr.verifier.ObservedProperty
import hu.bme.mit.semantifyr.verifier.ObservedSlot
import hu.bme.mit.semantifyr.verifier.ObservedTransition
import hu.bme.mit.semantifyr.verifier.ObservedVariable
import hu.bme.mit.semantifyr.verifier.ReportAnnotation
import hu.bme.mit.semantifyr.verifier.ReportCall
import hu.bme.mit.semantifyr.verifier.ReportInitialEntry
import hu.bme.mit.semantifyr.verifier.ReportObservation
import hu.bme.mit.semantifyr.verifier.ReportPropertyValue
import hu.bme.mit.semantifyr.verifier.ReportState
import hu.bme.mit.semantifyr.verifier.ReportStep
import hu.bme.mit.semantifyr.verifier.ReportTrace
import hu.bme.mit.semantifyr.verifier.ReportType
import hu.bme.mit.semantifyr.verifier.ReportValue

class ReportTraceTransformer @Inject constructor(
    private val oxstsQualifiedNameProvider: OxstsQualifiedNameProvider,
    private val reportValueConverter: ReportValueConverter,
    private val redefinitionHandler: RedefinitionHandler,
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    private val constantExpressionEvaluatorProvider: ConstantExpressionEvaluatorProvider,
) {

    private class ReportEntry(
        val key: String,
        val type: ReportType,
        val value: ReportValue,
        val slot: ObservedSlot? = null,
    )

    fun transform(classWitness: ClassWitness, compilation: FlattenedCompilationContext): ReportTrace {
        checkRootName(compilation)
        val siteOrder = siteOrder(compilation)
        val states = listOf(classWitness.initializedState) + classWitness.transitionStates
        val entries = states.map {
            entries(it)
        }
        val variables = linkedMapOf<String, ObservedVariable>()
        for (stateEntries in entries) {
            for (entry in stateEntries) {
                variables.putIfAbsent(entry.key, ObservedVariable(entry.key, entry.type, entry.slot))
            }
        }
        val observations = compilation.transitionCallTraces.propertyObservations
        val (absent, reported) = compilation.transitionCallTraces.recordedProperties.partition {
            it.variable in classWitness.absentVariables
        }
        return ReportTrace(
            transitions = observedTransitions(compilation, siteOrder),
            variables = variables.values.toList(),
            initial = ReportInitialEntry(
                state = 0,
                calls = calls(classWitness.initializedState, compilation, siteOrder),
            ),
            states = entries.zip(states) { stateEntries, state ->
                ReportState(
                    stateEntries.associate {
                        it.key to it.value
                    },
                    reported.map {
                        val value = state.recordedValues[it.variable] ?: error("the observed property ${it.variable.name} has no value")
                        propertyValue(it, reportValueConverter.value(value))
                    },
                )
            },
            steps = classWitness.transitionStates.mapIndexed { index, target ->
                ReportStep(
                    source = index,
                    target = index + 1,
                    elapsed = target.elapsed,
                    calls = calls(target, compilation, siteOrder),
                )
            },
            properties = observations.map {
                it.propertyDeclaration
            }.distinct().map {
                ObservedProperty(
                    property = oxstsQualifiedNameProvider.getFullyQualifiedNameString(it),
                    type = reportValueConverter.type(it.returnType),
                    annotations = annotations(it),
                )
            },
            constants = observations.filterIsInstance<PropertyObservation.Constant>().map {
                propertyValue(it, reportValueConverter.value(it.evaluation))
            },
            absent = absent.map {
                ReportObservation(
                    self = reportValueConverter.path(it.instance),
                    property = oxstsQualifiedNameProvider.getFullyQualifiedNameString(it.propertyDeclaration),
                )
            },
        )
    }

    private fun propertyValue(observation: PropertyObservation, value: ReportValue): ReportPropertyValue {
        return ReportPropertyValue(
            self = reportValueConverter.path(observation.instance),
            property = oxstsQualifiedNameProvider.getFullyQualifiedNameString(observation.propertyDeclaration),
            value = value,
        )
    }

    // the builtin annotations steer Semantifyr, the trace reader interprets those a library declares
    private fun annotations(declaration: RedefinableDeclaration): List<ReportAnnotation> {
        return generateSequence(declaration) {
            redefinitionHandler.getRedefinedDeclaration(it)
        }.flatMap {
            it.annotation?.annotations.orEmpty()
        }.filterNot {
            builtinSymbolResolver.isBuiltin(it.declaration)
        }.map { annotation ->
            ReportAnnotation(
                annotation = oxstsQualifiedNameProvider.getFullyQualifiedNameString(annotation.declaration),
                arguments = annotation.declaration.parameters.mapNotNull { parameter ->
                    OxstsUtils.getAnnotationValue(annotation, parameter)?.let {
                        parameter.name to reportValueConverter.value(constantExpressionEvaluatorProvider.evaluate(it))
                    }
                }.toMap(),
            )
        }.toList()
    }

    private fun checkRootName(compilation: FlattenedCompilationContext) {
        val names = compilation.rootInstance.children.map {
            it.domain
        }.filter {
            it.eContainer() !is OxstsModelPackage
        }.filterIsInstance<NamedElement>().map {
            it.name
        }
        if (names != listOf(InstanceNames.ROOT_FEATURE_NAME)) {
            error("the root instance is named ${InstanceNames.ROOT_FEATURE_NAME} by convention, the verified model names it ${names.joinToString(", ")}")
        }
    }

    private fun siteOrder(compilation: FlattenedCompilationContext): Map<VariableDeclaration, Int> {
        val order = linkedMapOf<VariableDeclaration, Int>()
        for (assignment in compilation.inlinedOxsts.eAllOfType<AssignmentOperation>()) {
            val variable = (assignment.reference as? ElementReference)?.element as? VariableDeclaration ?: continue
            val value = assignment.expression
            if (variable in compilation.transitionCallTraces.tracerVariables && value is LiteralBoolean && value.isValue) {
                order.putIfAbsent(variable, order.size)
            }
        }
        return order
    }

    private fun observedTransitions(compilation: FlattenedCompilationContext, siteOrder: Map<VariableDeclaration, Int>): List<ObservedTransition> {
        return siteOrder.keys.map {
            compilation.transitionCallTraces.getTransitionCallTrace(it).transitionDeclaration
        }.distinct().map { transition ->
            ObservedTransition(
                transition = oxstsQualifiedNameProvider.getFullyQualifiedNameString(transition),
                parameters = transition.parameters.map {
                    ObservedParameter(it.name, reportValueConverter.type(it.typeSpecification))
                },
                annotations = annotations(transition),
            )
        }
    }

    private fun calls(
        state: ClassWitnessState,
        compilation: FlattenedCompilationContext,
        siteOrder: Map<VariableDeclaration, Int>,
    ): List<ReportCall> {
        val sites = state.activatedTraces.map {
            it.variable
        }.sortedBy {
            siteOrder[it] ?: error("the tracer ${it.name} is set in the witness and at no call site")
        }.map {
            compilation.transitionCallTraces.getTransitionCallTrace(it)
        }
        val activated = sites.toSet()
        val childrenByParent = sites.groupBy {
            val parent = it.parent
            if (parent != null && parent !in activated) {
                error("the call of ${oxstsQualifiedNameProvider.getFullyQualifiedNameString(it.transitionDeclaration)} on ${reportValueConverter.path(it.self)} ran without the call that encloses it")
            }
            parent
        }

        fun build(site: TransitionCallTrace): ReportCall {
            return ReportCall(
                self = reportValueConverter.path(site.self),
                transition = oxstsQualifiedNameProvider.getFullyQualifiedNameString(site.transitionDeclaration),
                arguments = arguments(site, state),
                calls = childrenByParent[site].orEmpty().map {
                    build(it)
                },
            )
        }

        return childrenByParent[null].orEmpty().map {
            build(it)
        }
    }

    private fun arguments(site: TransitionCallTrace, state: ClassWitnessState): Map<String, ReportValue> {
        return site.arguments.associate {
            val value = when (it) {
                is ArgumentTrace.Constant -> reportValueConverter.value(it.evaluation)
                is ArgumentTrace.Recorded -> reportValueConverter.value(
                    state.recordedValues[it.variable] ?: error("the recorded argument ${it.variable.name} has no value"),
                )
            }
            it.parameterDeclaration.name to value
        }
    }

    private fun entries(state: ClassWitnessState): List<ReportEntry> {
        val groups = linkedMapOf<String, EntryGroup>()
        for (stateValue in state.values) {
            val variable = stateValue.variable
            val recordField = variable.recordField
            if (recordField == null) {
                val entry = entry(variable, reportValueConverter.value(stateValue.value))
                groups[entry.key] = EntryGroup.Single(entry)
                continue
            }
            val group = groups.getOrPut(reportValueConverter.path(variable.reference)) {
                EntryGroup.Record(
                    reportValueConverter.type(variable.declaredVariable.typeSpecification),
                    variable.arraySlot?.let {
                        observedSlot(variable, it)
                    },
                )
            } as EntryGroup.Record
            val fields = recordField.fields.dropLast(1).fold(group.fields) { fields, field ->
                fields.nested.getOrPut(field.name) {
                    RecordFields()
                }
            }
            fields.values[recordField.fields.last().name] = reportValueConverter.value(stateValue.value)
        }
        for (clockValue in state.clockValues) {
            val entry = entry(clockValue.variable, ReportValue.of(clockValue.value))
            groups[entry.key] = EntryGroup.Single(entry)
        }
        return groups.map { (key, group) ->
            when (group) {
                is EntryGroup.Single -> group.entry
                is EntryGroup.Record -> ReportEntry(key, group.type, group.fields.toValue(), group.slot)
            }
        }
    }

    private fun entry(variable: ClassWitnessVariable, value: ReportValue): ReportEntry {
        return ReportEntry(
            key = reportValueConverter.path(variable.reference),
            type = reportValueConverter.type(variable.declaredVariable.typeSpecification),
            value = value,
            slot = variable.arraySlot?.let {
                observedSlot(variable, it)
            },
        )
    }

    private fun observedSlot(variable: ClassWitnessVariable, arraySlot: ArraySlot): ObservedSlot {
        return ObservedSlot(
            array = reportValueConverter.path(variable.declaredReference),
            index = arraySlot.index,
            size = arraySlot.size,
        )
    }

    private class RecordFields {
        val values = linkedMapOf<String, ReportValue>()
        val nested = linkedMapOf<String, RecordFields>()

        fun toValue(): ReportValue {
            return ReportValue.Record(
                values + nested.mapValues {
                    it.value.toValue()
                },
            )
        }
    }

    private sealed interface EntryGroup {
        class Single(val entry: ReportEntry) : EntryGroup

        class Record(val type: ReportType, val slot: ObservedSlot?) : EntryGroup {
            val fields = RecordFields()
        }
    }
}
