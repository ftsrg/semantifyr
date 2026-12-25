/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.serialization

import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AG
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Action
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AnyPortEventReference
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AnyTrigger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ArithmeticBinaryOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ArithmeticOp
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ArithmeticUnaryOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AssignmentAction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AsynchronousAdapterDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AsynchronousCompositeComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Block
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.BooleanOp
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.BooleanOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.BooleanType
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.CascadeComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Channel
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ClockDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ClockTickReference
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComparisonOp
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComparisonOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComponentInstance
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.CompositeComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ControlFunction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ControlSpecification
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.DirectReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.DiscardStrategy
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EF
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventDirection
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventParameterReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventPassing
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventTrigger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Expression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.FieldDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaUtils
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GuardEvaluation
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.InitialState
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.InstanceElementExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.InstancePortReference
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.IntegerType
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.InterfaceDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralBoolean
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralInteger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.MessageQueue
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.MessageReference
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.MessageTrigger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.NamedElement
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.NegationOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ParameterDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Persistency
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.PortBinding
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.PortDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.PortEventReference
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RaiseEventAct
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RaiseEventAction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RealizationMode
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RecordAccessExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RecordLiteralExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RecordType
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Region
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ScheduledAsynchronousCompositeComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.SchedulingOrder
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.SetTimeoutAction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ShallowHistoryState
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.State
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StateNode
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StateReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StatechartDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.SyncComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TemporalOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TimeSpecification
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TimeoutDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TimeoutTrigger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Transition
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TransitionPriority
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Trigger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Type
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TypeDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.UnaryOp
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VariableDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VariableReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration
import hu.bme.mit.semantifyr.utils.text.IndentingStringBuilder
import hu.bme.mit.semantifyr.utils.text.buildIndented
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.nodemodel.util.NodeModelUtils

class GammaToOxstsSerializer(
    private val nameMap: GammaNameMap,
    private val timeUnitMilliseconds: Int,
) {

    fun transformToOxsts(gammaPackage: GammaModelPackage) = buildIndented {
        UnmappedGammaConstructs.check(gammaPackage)
        appendLine("package ${markQualifiedName(gammaPackage.name)}")
        appendLine()
        appendLine("import semantifyr::gamma::expressions")
        appendLine("import semantifyr::gamma::variables")
        appendLine("import semantifyr::gamma::statecharts")
        appendLine("import semantifyr::gamma::components")
        appendLine("import semantifyr::gamma::triggers")
        appendLine("import semantifyr::gamma::actions")
        appendLine("import semantifyr::gamma::events")
        appendLine("import semantifyr::gamma::ports")
        appendLine("import semantifyr::gamma::verification")
        appendLine("import semantifyr::gamma::asynchronous")
        for (importStatement in gammaPackage.imports) {
            appendLine("import ${markQualifiedName(importStatement.importedPackage.name)}")
        }
        appendLine()

        for (typeDeclaration in gammaPackage.typeDeclarations) {
            if (typeDeclaration.type is RecordType) {
                serializeRecord(typeDeclaration)
            }
        }

        for (interfaceDeclaration in gammaPackage.interfaces) {
            serialize(interfaceDeclaration)
        }

        for (component in gammaPackage.components) {
            serialize(component)
        }

        for (verificationCase in gammaPackage.verificationCases) {
            serialize(verificationCase)
        }
    }

    private fun IndentingStringBuilder.serializeRecord(typeDeclaration: TypeDeclaration) {
        val recordType = typeDeclaration.type as RecordType
        val recordName = nameMap.declare(typeDeclaration.eContainer(), typeDeclaration, markName(typeDeclaration.name))
        val qualifiedRecord = qualifiedClassName(typeDeclaration)

        appendIndent("record $recordName") {
            for (field in recordType.fields) {
                val fieldName = nameMap.declare(typeDeclaration, field, markName(field.name))
                appendLine("var $fieldName: ${oxstsType(field.type)} := ${defaultValue(field.type)}")
            }
        }

        appendIndent("class $PARAMETER_CLASS$recordName : Parameter") {
            appendLine("var value: $qualifiedRecord := ${defaultValue(recordType)}")
            appendLine("var queued: $qualifiedRecord[slots] := [${defaultValue(recordType)}, ...]")
            appendLine()
            appendIndent("redefine prop evaluate(): $qualifiedRecord") {
                appendLine("return value")
            }
            appendLine()
            appendIndent("redefine tran set(value: $qualifiedRecord)") {
                appendLine("self.value := value")
            }
            appendLine()
            appendIndent("redefine tran reset()") {
                appendLine("value := ${defaultValue(recordType)}")
            }
            appendLine()
            appendIndent("redefine tran havoc()") {
                appendLine("havoc(value)")
            }
            appendLine()
            appendIndent("redefine prop head(): $qualifiedRecord") {
                appendLine("return queued[0]")
            }
            appendLine()
            appendIndent("redefine tran store(slot: int, value: $qualifiedRecord)") {
                appendLine("queued[slot] := value")
            }
            appendLine()
            appendIndent("redefine tran storeArbitrary(slot: int)") {
                appendLine("var value: $qualifiedRecord := ${defaultValue(recordType)}")
                appendLine("havoc(value)")
                appendLine("queued[slot] := value")
            }
            appendLine()
            appendIndent("redefine tran shift()") {
                appendIndent("inline for (slot in 0..<slots - 1)") {
                    appendLine("queued[slot] := queued[slot + 1]")
                }
                appendLine("queued[slots - 1] := ${defaultValue(recordType)}")
            }
            appendLine()
            appendIndent("redefine tran clear()") {
                appendIndent("inline for (slot in 0..<slots)") {
                    appendLine("queued[slot] := ${defaultValue(recordType)}")
                }
            }
        }

        appendIndent("class $VARIABLE_CLASS$recordName : Variable") {
            val defaults = leafFieldBindings(recordType)
            for (binding in defaults) {
                appendLine("refers ${binding.name}: ${oxstsType(binding.path.last().type)} = ${defaultValue(binding.path.last().type)}")
            }
            appendLine()
            appendLine("var variable: $qualifiedRecord := ${initializer(recordType, emptyList(), defaults)}")
            appendLine()
            appendIndent("redefine prop evaluate(): $qualifiedRecord") {
                appendLine("return variable")
            }
            appendLine()
            appendIndent("redefine tran set(value: $qualifiedRecord)") {
                appendLine("variable := value")
            }
            appendLine()
            appendIndent("redefine tran restore()") {
                appendLine("variable := ${initializer(recordType, emptyList(), defaults)}")
            }
        }

        for (field in recordType.fields) {
            appendIndent("class ${accessClassNames(gammaPackageOf(typeDeclaration)).getValue(field)} : FieldAccessExpression") {
                appendIndent("redefine prop evaluate(): any") {
                    appendLine("return (operand.evaluate() as $qualifiedRecord).${markName(field.name)}")
                }
                appendLine()
                appendIndent("redefine prop updated(original: any, value: any): any") {
                    val fields = recordType.fields.joinToString(", ") {
                        if (it == field) {
                            "${markName(it.name)} = value as ${oxstsType(it.type)}"
                        } else {
                            "${markName(it.name)} = (original as $qualifiedRecord).${markName(it.name)}"
                        }
                    }
                    appendLine("return $qualifiedRecord { $fields }")
                }
            }
        }
    }

    private class DefaultBinding(
        val path: List<FieldDeclaration>,
        val name: String,
    )

    private fun leafFieldBindings(recordType: RecordType): List<DefaultBinding> {
        val bindings = mutableListOf<DefaultBinding>()
        val taken = mutableSetOf<String>()
        fun collect(type: RecordType, prefix: List<FieldDeclaration>) {
            for (field in type.fields) {
                val path = prefix + field
                val fieldRecord = recordTypeOf(field.type)
                if (fieldRecord != null) {
                    collect(fieldRecord, path)
                    continue
                }
                val derived = "default" + path.joinToString("") {
                    markName(it.name)
                }
                var name = derived
                var number = 2
                while (!taken.add(name)) {
                    name = "${derived}_$number"
                    number++
                }
                bindings += DefaultBinding(path, name)
            }
        }
        collect(recordType, emptyList())
        return bindings
    }

    private fun initializer(
        recordType: RecordType,
        prefix: List<FieldDeclaration>,
        defaults: List<DefaultBinding>,
    ): String {
        val fields = recordType.fields.joinToString(", ") { field ->
            val path = prefix + field
            val fieldRecord = recordTypeOf(field.type)
            val value = if (fieldRecord != null) {
                initializer(fieldRecord, path, defaults)
            } else {
                defaults.single {
                    it.path == path
                }.name
            }
            "${markName(field.name)} = $value"
        }
        return "${qualifiedClassName(recordType.eContainer() as TypeDeclaration)} { $fields }"
    }

    private fun recordTypeOf(type: Type): RecordType? {
        return GammaUtils.resolveType(type) as? RecordType
    }

    private fun recordClassName(prefix: String, typeDeclaration: TypeDeclaration): String {
        return qualifiedName(typeDeclaration, "$prefix${markName(typeDeclaration.name)}")
    }

    private fun accessClassName(field: FieldDeclaration): String {
        return qualifiedName(field, accessClassNames(gammaPackageOf(field)).getValue(field))
    }

    private fun accessClassNames(gammaPackage: GammaModelPackage): Map<FieldDeclaration, String> {
        return accessClassNamesByPackage.getOrPut(gammaPackage) {
            val taken = mutableSetOf<String>()
            val packageNames = mutableMapOf<FieldDeclaration, String>()
            for (declaration in gammaPackage.typeDeclarations) {
                val recordType = declaration.type as? RecordType ?: continue
                for (recordField in recordType.fields) {
                    val derived = "$ACCESS_CLASS${markName(declaration.name)}${markName(recordField.name)}"
                    var name = derived
                    var number = 2
                    while (!taken.add(name)) {
                        name = "${derived}_$number"
                        number++
                    }
                    packageNames[recordField] = name
                }
            }
            packageNames
        }
    }

    private fun gammaPackageOf(element: EObject): GammaModelPackage {
        return EcoreUtil2.getContainerOfType(element, GammaModelPackage::class.java)
    }

    private val accessClassNamesByPackage = mutableMapOf<GammaModelPackage, Map<FieldDeclaration, String>>()

    private fun oxstsType(type: Type): String {
        return when (val resolved = GammaUtils.resolveType(type)) {
            is IntegerType -> "int"
            is BooleanType -> "bool"
            is RecordType -> qualifiedClassName(resolved.eContainer() as TypeDeclaration)
            else -> error("Unknown type: $type")
        }
    }

    private fun defaultValue(type: Type): String {
        return when (val resolved = GammaUtils.resolveType(type)) {
            is IntegerType -> "0"
            is BooleanType -> "false"
            is RecordType -> {
                val first = resolved.fields.first()
                "${qualifiedClassName(resolved.eContainer() as TypeDeclaration)} { ${markName(first.name)} = ${defaultValue(first.type)} }"
            }
            else -> error("Unknown type: $type")
        }
    }

    private fun variableClassName(type: Type): String {
        return when (val resolved = GammaUtils.resolveType(type)) {
            is IntegerType -> "IntegerVariable"
            is BooleanType -> "BooleanVariable"
            is RecordType -> recordClassName(VARIABLE_CLASS, resolved.eContainer() as TypeDeclaration)
            else -> error("Unknown type: $type")
        }
    }

    private fun parameterClassName(type: Type): String {
        return when (val resolved = GammaUtils.resolveType(type)) {
            is IntegerType -> "IntegerParameter"
            is BooleanType -> "BooleanParameter"
            is RecordType -> recordClassName(PARAMETER_CLASS, resolved.eContainer() as TypeDeclaration)
            else -> error("Unknown type: $type")
        }
    }

    private fun IndentingStringBuilder.serialize(interfaceDeclaration: InterfaceDeclaration) {
        for (event in interfaceDeclaration.events) {
            serializeDeclarations(event)
        }
        val events = GammaUtils.getAllEvents(interfaceDeclaration)
        val parent = interfaceDeclaration.parents.singleOrNull()
        val superclass = if (parent != null) {
            qualifiedClassName(parent)
        } else {
            "Interface"
        }
        appendIndent("class ${markName(interfaceDeclaration.name)} : $superclass") {
            for ((index, event) in events.withIndex()) {
                if (parent != null && event !in interfaceDeclaration.events) {
                    declareEvent(interfaceDeclaration, event)
                } else {
                    serialize(interfaceDeclaration, event, index)
                }
            }
        }
    }

    private fun declareEvent(interfaceDeclaration: InterfaceDeclaration, event: EventDeclaration) {
        for (half in eventHalves(event)) {
            nameMap.declare(interfaceDeclaration, event, half.name)
        }
    }

    private class EventHalf(
        val name: String,
        val subsets: String,
    )

    private fun eventHalves(event: EventDeclaration): List<EventHalf> {
        return when (event.direction) {
            EventDirection.IN -> listOf(EventHalf(markName(event.name), "inputEvents"))
            EventDirection.OUT -> listOf(EventHalf(markName(event.name), "outputEvents"))
            EventDirection.INOUT -> listOf(
                EventHalf("$INPUT_HALF${markName(event.name)}", "inputEvents"),
                EventHalf("$OUTPUT_HALF${markName(event.name)}", "outputEvents"),
            )
        }
    }

    private fun IndentingStringBuilder.serializeDeclarations(event: EventDeclaration) {
        appendLine("global containment ${declarationName(event)}: EventDeclaration")
        for (parameter in event.parameters) {
            appendLine("global containment ${declarationName(parameter)}: ParameterDeclaration")
        }
    }

    private fun declarationName(event: EventDeclaration): String {
        val interfaceDeclaration = event.eContainer() as InterfaceDeclaration
        return nameMap.declareGenerated(gammaPackageOf(event), event, "$DECLARATION_GLOBAL${markName(interfaceDeclaration.name)}_${markName(event.name)}")
    }

    private fun declarationName(parameter: ParameterDeclaration): String {
        val event = parameter.eContainer() as EventDeclaration
        val interfaceDeclaration = event.eContainer() as InterfaceDeclaration
        return nameMap.declareGenerated(gammaPackageOf(parameter), parameter, "$DECLARATION_GLOBAL${markName(interfaceDeclaration.name)}_${markName(event.name)}_${markName(parameter.name)}")
    }

    private fun qualifiedName(element: EObject, name: String): String {
        return "${markQualifiedName(gammaPackageOf(element).name)}::$name"
    }

    private fun declarationReference(event: EventDeclaration): String {
        return qualifiedName(event, declarationName(event))
    }

    private fun declarationReference(parameter: ParameterDeclaration): String {
        return qualifiedName(parameter, declarationName(parameter))
    }

    private fun IndentingStringBuilder.serialize(
        interfaceDeclaration: InterfaceDeclaration,
        event: EventDeclaration,
        index: Int,
    ) {
        for (half in eventHalves(event)) {
            val name = nameMap.declare(interfaceDeclaration, event, half.name)
            appendIndent("contains $name: Event subsets ${half.subsets}") {
                appendLine("redefine refers declaration: EventDeclaration = ${declarationReference(event)}")
                appendLine("redefine refers index: int = $index")
                if (event.persistency == Persistency.PERSISTENT) {
                    appendLine("redefine refers persistent: bool = true")
                }
                for ((parameterIndex, parameter) in event.parameters.withIndex()) {
                    serialize(event, parameter, parameterIndex)
                }
            }
        }
    }

    private fun IndentingStringBuilder.serialize(
        event: EventDeclaration,
        parameter: ParameterDeclaration,
        index: Int,
    ) {
        val name = nameMap.declare(event, parameter, markName(parameter.name))
        appendIndent("contains $name: ${parameterClassName(parameter.type)} subsets parameters") {
            appendLine("redefine refers declaration: ParameterDeclaration = ${declarationReference(parameter)}")
            appendLine("redefine refers index: int = $index")
        }
    }

    private fun IndentingStringBuilder.serialize(component: ComponentDeclaration) = when (component) {
        is SyncComponentDeclaration -> {
            serializeComposite(component, "SyncComponent")
        }
        is CascadeComponentDeclaration -> {
            serializeComposite(component, "CascadeComponent")
        }
        is AsynchronousCompositeComponentDeclaration -> {
            serializeComposite(component, "AsynchronousCompositeComponent")
        }
        is ScheduledAsynchronousCompositeComponentDeclaration -> {
            serializeComposite(component, "ScheduledAsynchronousCompositeComponent")
        }
        is AsynchronousAdapterDeclaration -> {
            serialize(component)
        }
        is StatechartDeclaration -> {
            serializeWithAdapter(component)
        }
        else -> {
            error("Unknown component type: $component")
        }
    }

    private fun IndentingStringBuilder.serializeWithAdapter(statechart: StatechartDeclaration) {
        serialize(statechart)
        if (statechart.isAsynchronous) {
            serializeDefaultAdapter(statechart)
        }
    }

    private fun IndentingStringBuilder.serializeDefaultAdapter(statechart: StatechartDeclaration) {
        nameMap.declare(statechart, statechart, WRAPPED_FEATURE)
        appendIndent("class ${defaultAdapterClassName(statechart)} : DefaultAdapter") {
            appendLine("redefine contains wrapped: ${qualifiedClassName(statechart)}")
            if (statechart.capacity != null) {
                appendLine("redefine refers queueCapacity: int = ${capacity(statechart.capacity)}")
            }
        }
    }

    private fun defaultAdapterClassName(statechart: StatechartDeclaration): String {
        return "$ADAPTER_CLASS${statechart.name}"
    }

    private fun capacity(expression: Expression): Int {
        return GammaUtils.evaluateInteger(expression) ?: error("The capacity of a queue is not a constant")
    }

    private fun componentClassName(component: ComponentDeclaration): String {
        if (component is StatechartDeclaration && component.isAsynchronous) {
            return qualifiedName(component, defaultAdapterClassName(component))
        }
        return qualifiedClassName(component)
    }

    private fun IndentingStringBuilder.serialize(adapter: AsynchronousAdapterDeclaration) {
        val wrapped = adapter.wrappedComponent
        val wrappedFeature = nameMap.declareTyped(adapter, wrapped, markName(wrapped.name), wrapped.component)
        appendIndent("class ${markName(adapter.name)} : AsynchronousAdapter") {
            appendLine("contains $wrappedFeature: ${componentClassName(wrapped.component)} redefines wrapped")
            for (port in adapter.ports) {
                serialize(port)
            }

            for (port in wrapped.component.ports) {
                val name = nameMap.declare(adapter, port, markName(port.name))
                appendLine("refers $name: Port subsets ports = $wrappedFeature.$name")
            }

            for (clock in adapter.clocks) {
                serialize(clock)
            }

            for ((position, queue) in adapter.messageQueues.withIndex()) {
                serialize(queue, position)
            }

            for ((index, specification) in adapter.controlSpecifications.withIndex()) {
                serialize(specification, index)
            }
        }
    }

    private fun IndentingStringBuilder.serialize(clock: ClockDeclaration) {
        val name = nameMap.declare(clock.eContainer(), clock, markName(clock.name))
        val rate = GammaUtils.evaluateInteger(clock.value) ?: error("The rate of clock '${clock.name}' is not a constant")
        appendIndent("contains $name: Clock subsets clocks") {
            appendLine("redefine refers rate: int = ${GammaTime.inUnit(rate, clock.unit, timeUnitMilliseconds)}")
        }
    }

    private fun IndentingStringBuilder.serialize(queue: MessageQueue, position: Int) {
        val name = nameMap.declare(queue.eContainer(), queue, markName(queue.name))
        appendIndent("contains $name: MessageQueue subsets queues") {
            appendLine("redefine refers position: int = $position")
            appendLine("redefine refers priority: int = ${queue.priority}")
            appendLine("redefine refers capacity: int = ${capacity(queue.capacity)}")
            appendLine("redefine refers discardStrategy: DiscardStrategy = DiscardStrategy::${getDiscardStrategy(queue.discardStrategy)}")
            for ((passingPosition, passing) in queue.eventPassings.withIndex()) {
                serialize(passing, passingPosition)
            }
        }
    }

    private fun IndentingStringBuilder.serialize(passing: EventPassing, position: Int) {
        appendIndent("contains $EVENT_PASSING$position: EventPassing subsets passings") {
            appendLine("redefine refers position: int = $position")
            serialize(passing.source, "source")
            if (passing.target != null) {
                serialize(passing.target, "target")
            }
        }
    }

    private fun IndentingStringBuilder.serialize(specification: ControlSpecification, index: Int) {
        appendIndent("contains $CONTROL_SPECIFICATION$index: ControlSpecification subsets controlSpecifications") {
            when (val trigger = specification.trigger) {
                is AnyTrigger -> {
                    appendLine("redefine contains trigger: AnyTrigger")
                }
                is MessageTrigger -> {
                    appendIndent("redefine contains trigger: MessageTrigger") {
                        serialize(trigger.reference, "reference")
                    }
                }
                else -> {
                    error("Unknown control trigger type: $trigger")
                }
            }
            appendLine("redefine refers controlFunction: ControlFunction = ControlFunction::${getControlFunction(specification.controlFunction)}")
        }
    }

    private fun IndentingStringBuilder.serialize(reference: MessageReference, redefines: String) {
        when (reference) {
            is PortEventReference -> {
                appendIndent("redefine contains $redefines: PortEventReference") {
                    appendLine("redefine refers port: Port = ${markName(reference.port.name)}")
                    appendLine("redefine refers declaration: EventDeclaration = ${declarationReference(reference.event)}")
                }
            }
            is AnyPortEventReference -> {
                appendIndent("redefine contains $redefines: AnyPortEventReference") {
                    appendLine("redefine refers port: Port = ${markName(reference.port.name)}")
                }
            }
            is ClockTickReference -> {
                appendIndent("redefine contains $redefines: ClockTickReference") {
                    appendLine("redefine refers clock: Clock = ${markName(reference.clock.name)}")
                }
            }
            else -> {
                error("Unknown message reference type: $reference")
            }
        }
    }

    private fun getDiscardStrategy(discardStrategy: DiscardStrategy): String {
        return when (discardStrategy) {
            DiscardStrategy.INCOMING -> "Incoming"
            DiscardStrategy.OLDEST -> "Oldest"
        }
    }

    private fun getControlFunction(controlFunction: ControlFunction): String {
        return when (controlFunction) {
            ControlFunction.RUN_ONCE -> "RunOnce"
            ControlFunction.RUN_TO_COMPLETION -> error("The full-step control function is refused")
            ControlFunction.RESET -> "Reset"
            ControlFunction.RESET_MESSAGE_QUEUE -> "ResetMessageQueue"
            ControlFunction.RESET_MESSAGE_QUEUES -> "ResetMessageQueues"
            ControlFunction.RESET_OTHER_MESSAGE_QUEUES -> "ResetOtherMessageQueues"
        }
    }

    private fun IndentingStringBuilder.serializeComposite(component: CompositeComponentDeclaration, superclass: String) {
        appendIndent("class ${markName(component.name)} : $superclass") {
            serializeSchedulingConstraint(component)

            val boundPorts = component.bindings.map {
                it.port
            }.toSet()
            for (port in component.ports - boundPorts) {
                serialize(port)
            }

            for (portBinding in component.bindings) {
                serialize(portBinding)
            }

            val instanceFeature = if (GammaUtils.isAsynchronous(component)) {
                "adapters"
            } else {
                "components"
            }
            for (instance in component.components) {
                val name = nameMap.declareTyped(component, instance, markName(instance.name), instance.component)
                appendLine("contains $name: ${componentClassName(instance.component)} subsets $instanceFeature")
            }

            for (channel in component.channels) {
                serialize(channel)
            }

            if (component is CascadeComponentDeclaration) {
                serializeExecutionList(component.executionList, "ExecutionStep", "component: Component")
            }
            if (component is ScheduledAsynchronousCompositeComponentDeclaration) {
                serializeExecutionList(component.executionList, "AsynchronousExecutionStep", "adapter: AsynchronousAdapter")
            }
        }
    }

    private fun IndentingStringBuilder.serializeExecutionList(
        executionList: List<ComponentInstance>,
        stepClass: String,
        instanceFeature: String,
    ) {
        for ((position, instance) in executionList.withIndex()) {
            appendIndent("contains $EXECUTION_STEP$position: $stepClass subsets executionSteps") {
                appendLine("redefine refers $instanceFeature = ${markName(instance.name)}")
            }
        }
    }

    private fun IndentingStringBuilder.serializeSchedulingConstraint(component: ComponentDeclaration) {
        // the validator lets a component hold one constraint
        val constraint = component.schedulingConstraints.firstOrNull() ?: return
        appendIndent("contains $SCHEDULING_CONSTRAINT: SchedulingConstraint subsets schedulingConstraint") {
            appendLine("redefine refers minimumPeriod: int = ${inUnit(constraint.minimumPeriod)}")
            appendLine("redefine refers maximumPeriod: int = ${inUnit(constraint.maximumPeriod)}")
        }
    }

    private fun getPortType(port: PortDeclaration): String {
        return when (port.realizationMode) {
            RealizationMode.PROVIDED -> "ProvidedPort"
            RealizationMode.REQUIRED -> "RequiredPort"
        }
    }

    private fun IndentingStringBuilder.serialize(port: PortDeclaration) {
        val name = nameMap.declare(port.eContainer(), port, markName(port.name))
        appendIndent("contains $name: ${getPortType(port)} subsets ports") {
            val interfaceName = nameMap.declare(port, port.`interface`, "interface")
            appendLine("redefine contains $interfaceName: ${qualifiedClassName(port.`interface`)}")
        }
    }

    private fun IndentingStringBuilder.serialize(portBinding: PortBinding) {
        val name = nameMap.declare(portBinding.eContainer(), portBinding.port, markName(portBinding.port.name))
        appendLine("refers $name: Port subsets ports = ${instancePortPath(portBinding.boundPort)}")
    }

    private fun IndentingStringBuilder.serialize(channel: Channel) {
        val name = nameMap.declareGenerated(channel.eContainer(), channel, deriveName(channel))
        appendIndent("contains $name: Channel subsets channels") {
            appendLine("redefine refers inputPort: Port = ${instancePortPath(channel.providedPort)}")
            appendLine("redefine refers outputPort: Port = ${instancePortPath(channel.requiredPort)}")
        }
    }

    private fun instancePortPath(reference: InstancePortReference): String {
        val path = mutableListOf(markName(reference.instance.name))
        if (isAsynchronousStatechart(reference.instance.component)) {
            path += WRAPPED_FEATURE
        }
        path += markName(reference.port.name)
        return path.joinToString(".")
    }

    private fun qualifiedClassName(element: NamedElement): String {
        return qualifiedName(element, markName(element.name))
    }

    private fun getRegionSchedule(schedulingOrder: SchedulingOrder): String {
        return when (schedulingOrder) {
            SchedulingOrder.TOP_DOWN -> "TopDown"
            SchedulingOrder.BOTTOM_UP -> "BottomUp"
        }
    }

    private fun getTransitionPriority(transitionPriority: TransitionPriority): String {
        return when (transitionPriority) {
            TransitionPriority.OFF -> "Off"
            TransitionPriority.ORDER_BASED -> "OrderBased"
            TransitionPriority.VALUE_BASED -> "ValueBased"
        }
    }

    private fun getGuardEvaluation(guardEvaluation: GuardEvaluation): String {
        return when (guardEvaluation) {
            GuardEvaluation.ON_THE_FLY -> "OnTheFly"
            GuardEvaluation.BEGINNING_OF_STEP -> "BeginningOfStep"
        }
    }

    private fun IndentingStringBuilder.serialize(statechart: StatechartDeclaration) {
        appendIndent("class ${markName(statechart.name)} : Statechart") {
            appendLine("redefine refers regionSchedule: RegionSchedule = RegionSchedule::${getRegionSchedule(statechart.schedulingOrder)}")
            appendLine("redefine refers transitionPriority: TransitionPriority = TransitionPriority::${getTransitionPriority(statechart.transitionPriority)}")
            appendLine("redefine refers guardEvaluation: GuardEvaluation = GuardEvaluation::${getGuardEvaluation(statechart.guardEvaluation)}")

            serializeSchedulingConstraint(statechart)

            for (port in statechart.ports) {
                serialize(port)
            }

            for (variable in statechart.variables) {
                serialize(variable)
            }

            for (timeout in statechart.timeouts) {
                serialize(timeout)
            }

            for (region in statechart.regions) {
                serialize(region)
            }

            for (transition in statechart.transitions) {
                serialize(statechart, transition)
            }
        }
    }

    private fun IndentingStringBuilder.serialize(variable: VariableDeclaration) {
        val name = nameMap.declare(variable.eContainer(), variable, markName(variable.name))
        appendIndent("contains $name: ${variableClassName(variable.type)} subsets variables") {
            val default = variable.default ?: return@appendIndent
            if (default is RecordLiteralExpression) {
                val recordType = recordTypeOf(variable.type) ?: error("Variable '${variable.name}' is not of a record type")
                val bindings = leafFieldBindings(recordType)
                for (leaf in literalLeaves(default, emptyList())) {
                    val binding = bindings.single {
                        it.path == leaf.path
                    }
                    appendLine("redefine refers ${binding.name}: ${oxstsType(leaf.path.last().type)} = ${serializeInline(leaf.value)}")
                }
            } else {
                appendLine("redefine refers defaultValue: ${oxstsType(variable.type)} = ${serializeInline(default)}")
            }
        }
    }

    private class LiteralLeaf(
        val path: List<FieldDeclaration>,
        val value: Expression,
    )

    private fun literalLeaves(literal: RecordLiteralExpression, prefix: List<FieldDeclaration>): List<LiteralLeaf> {
        return literal.fieldAssignments.flatMap {
            val path = prefix + it.field
            val value = it.value
            if (value is RecordLiteralExpression) {
                literalLeaves(value, path)
            } else {
                listOf(LiteralLeaf(path, value))
            }
        }
    }

    private fun IndentingStringBuilder.serialize(timeout: TimeoutDeclaration) {
        val name = nameMap.declare(timeout.eContainer(), timeout, markName(timeout.name))
        // the validator lets a timeout be set to one value only, so its first setting gives the value and the unit
        val setting = EcoreUtil2.getAllContentsOfType(timeout.eContainer(), SetTimeoutAction::class.java).firstOrNull {
            it.timeout == timeout
        }
        appendIndent("contains $name: Timeout subsets timeouts") {
            if (setting != null) {
                val value = GammaUtils.evaluateInteger(setting.value) ?: error("The value of timeout '${timeout.name}' is not a constant")
                appendLine("redefine refers value: int = ${GammaTime.inUnit(value, setting.unit, timeUnitMilliseconds)}")
            }
        }
    }

    private fun IndentingStringBuilder.serialize(region: Region) {
        val name = nameMap.declare(region.eContainer(), region, markName(region.name))
        appendIndent("contains $name: Region subsets regions") {
            for (initialState in region.stateNodes.filterIsInstance<InitialState>()) {
                appendLine("contains ${initialStateName(initialState)}: InitialState subsets initialStates")
            }

            for (state in region.stateNodes.filterIsInstance<State>()) {
                serialize(state)
            }

            for (history in region.stateNodes.filterIsInstance<ShallowHistoryState>()) {
                serialize(history)
            }
        }
    }

    private fun IndentingStringBuilder.serialize(state: State) {
        val name = nameMap.declare(state.eContainer(), state, markName(state.name))
        appendIndent("contains $name: State subsets states") {
            for (action in state.entryActions) {
                serialize(action, "entryActions")
            }

            for (action in state.exitActions) {
                serialize(action, "exitActions")
            }

            for (region in state.regions) {
                serialize(region)
            }
        }
    }

    private fun initialStateName(initialState: InitialState): String {
        return nameMap.declareGenerated(initialState.eContainer(), initialState, "$INITIAL_STATE${initialState.name}")
    }

    private fun IndentingStringBuilder.serialize(history: ShallowHistoryState) {
        val name = nameMap.declare(history.eContainer(), history, markName(history.name))
        appendLine("contains $name: ShallowHistory subsets shallowHistory")
    }

    private fun IndentingStringBuilder.serialize(statechart: StatechartDeclaration, transition: Transition) {
        if (transition.from is State) {
            serializeStateTransition(statechart, transition)
        } else {
            serializeEntryTransition(statechart, transition)
        }
    }

    private fun IndentingStringBuilder.serializeEntryTransition(statechart: StatechartDeclaration, transition: Transition) {
        val name = nameMap.declareGenerated(statechart, transition, "entry_to_${transition.to.name}")
        appendIndent("contains $name: EntryTransition subsets entryTransitions") {
            appendLine("redefine refers from: StateNode = ${statePath(transition.from)}")
            appendLine("redefine refers to: State = ${statePath(transition.to)}")
            for (action in transition.actions) {
                serialize(action, "actions")
            }
        }
    }

    private fun IndentingStringBuilder.serializeStateTransition(statechart: StatechartDeclaration, transition: Transition) {
        val derivedName = if (transition.name != null) {
            markName(transition.name)
        } else {
            deriveName(statechart, transition)
        }
        val name = nameMap.declareGenerated(statechart, transition, derivedName)
        appendIndent("contains $name: Transition subsets transitions") {
            appendLine("redefine refers from: State = ${statePath(transition.from)}")
            appendLine("redefine refers to: TransitionTarget = ${statePath(transition.to)}")
            appendLine("redefine refers priority: int = ${transition.priority}")

            if (transition.guard != null) {
                appendIndent("redefine contains guard: Guard") {
                    serialize(transition.guard, "expression")
                }
            }

            if (transition.trigger != null) {
                serialize(transition.trigger)
            }

            for (action in transition.actions) {
                serialize(action, "actions")
            }
        }
    }

    private fun statePath(stateNode: StateNode): String {
        val name = if (stateNode is InitialState) {
            initialStateName(stateNode)
        } else {
            markName(stateNode.name)
        }
        return (containmentPath(stateNode.eContainer()) + name).joinToString(".")
    }

    private fun IndentingStringBuilder.serialize(trigger: Trigger) = when (trigger) {
        is EventTrigger -> serialize(trigger)
        is TimeoutTrigger -> serialize(trigger)
        else -> error("Unknown trigger type: $trigger")
    }

    private fun IndentingStringBuilder.serialize(trigger: EventTrigger) {
        appendIndent("redefine contains trigger: EventTrigger") {
            appendLine("redefine refers port: Port = ${memberReference(trigger.port)}")
            appendLine("redefine refers declaration: EventDeclaration = ${declarationReference(trigger.event)}")
        }
    }

    private fun IndentingStringBuilder.serialize(trigger: TimeoutTrigger) {
        appendIndent("redefine contains trigger: TimeoutTrigger") {
            appendLine("redefine refers timeout: Timeout = ${memberReference(trigger.timeout)}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        action: Action,
        subsets: String,
    ): Unit = when (action) {
        is Block -> {
            for (inner in action.actions) {
                serialize(inner, subsets)
            }
        }
        is RaiseEventAction -> serialize(action, subsets)
        is SetTimeoutAction -> serialize(action, subsets)
        is AssignmentAction -> serialize(action, subsets)
        else -> error("Unknown action type: $action")
    }

    private fun deriveName(channel: Channel): String {
        val provided = "${channel.providedPort.instance.name}_${channel.providedPort.port.name}"
        val required = "${channel.requiredPort.instance.name}_${channel.requiredPort.port.name}"
        return "channel_${provided}_to_$required"
    }

    private fun deriveName(statechart: StatechartDeclaration, transition: Transition): String {
        val base = "transition_${transition.from.name}_to_${transition.to.name}"
        val collides = statechart.transitions.any {
            it !== transition && it.name == null && it.from == transition.from && it.to == transition.to
        }
        if (!collides || transition.trigger == null) {
            return base
        }

        return "${base}_on_${deriveName(transition.trigger)}"
    }

    private fun deriveName(trigger: Trigger) = when (trigger) {
        is EventTrigger -> "${trigger.port.name}_${trigger.event.name}"
        is TimeoutTrigger -> trigger.timeout.name
        else -> error("Unknown trigger type: $trigger")
    }

    private fun deriveName(
        action: Action,
        subsets: String,
    ): String {
        val prefix = when (subsets) {
            "entryActions" -> "entry_"
            "exitActions" -> "exit_"
            else -> ""
        }
        val derived = when (action) {
            is RaiseEventAction -> "raise_${action.port.name}_${action.event.name}"
            is SetTimeoutAction -> "set_${action.timeout.name}"
            is AssignmentAction -> "assign_${assignedVariable(action).name}"
            else -> error("Unknown action type: $action")
        }
        return "$prefix$derived"
    }

    private fun IndentingStringBuilder.serialize(
        action: RaiseEventAction,
        subsets: String,
    ) {
        val name = nameMap.declareGenerated(action.eContainer(), action, deriveName(action, subsets))
        appendIndent("contains $name: RaiseEventAction subsets $subsets") {
            appendLine("redefine refers port: Port = ${memberReference(action.port)}")
            appendLine("redefine refers declaration: EventDeclaration = ${declarationReference(action.event)}")
            for ((index, argument) in action.arguments.withIndex()) {
                val parameter = action.event.parameters[index]
                appendIndent("contains argument_${parameter.name}: Argument subsets arguments") {
                    appendLine("redefine refers declaration: ParameterDeclaration = ${declarationReference(parameter)}")
                    serialize(argument, "expression")
                }
            }
        }
    }

    private fun IndentingStringBuilder.serialize(
        action: SetTimeoutAction,
        subsets: String,
    ) {
        val name = nameMap.declareGenerated(action.eContainer(), action, deriveName(action, subsets))
        appendIndent("contains $name: SetTimeoutAction subsets $subsets") {
            appendLine("redefine refers timeout: Timeout = ${memberReference(action.timeout)}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        action: AssignmentAction,
        subsets: String,
    ) {
        val name = nameMap.declareGenerated(action.eContainer(), action, deriveName(action, subsets))
        appendIndent("contains $name: AssignmentAction subsets $subsets") {
            appendLine("redefine refers variable: Variable = ${memberReference(assignedVariable(action))}")
            serializeAssignedValue(fieldAccesses(action.reference), action.expression, "expression")
        }
    }

    private fun IndentingStringBuilder.serializeAssignedValue(
        accesses: List<RecordAccessExpression>,
        value: Expression,
        redefines: String,
    ) {
        if (accesses.isEmpty()) {
            serialize(value, redefines)
            return
        }
        appendIndent("redefine contains $redefines: FieldUpdateExpression") {
            serialize(accesses.first(), "field")
            serializeAssignedValue(accesses.drop(1), value, "value")
        }
    }

    private fun fieldAccesses(reference: Expression): List<RecordAccessExpression> {
        val accesses = mutableListOf<RecordAccessExpression>()
        var current = reference
        while (current is RecordAccessExpression) {
            accesses.add(0, current)
            current = current.operand
        }
        return accesses
    }

    private fun assignedVariable(action: AssignmentAction): VariableDeclaration {
        var reference = action.reference
        while (reference is RecordAccessExpression) {
            reference = reference.operand
        }
        return (reference as DirectReferenceExpression).declaration as VariableDeclaration
    }

    private fun IndentingStringBuilder.serialize(verificationCase: VerificationCaseDeclaration) {
        appendLine("@VerificationCase")
        appendIndent("class ${markName(verificationCase.name)} : GammaVerificationCase") {
            val component = verificationCase.component
            nameMap.declareTyped(verificationCase, component, CASE_COMPONENT, component)
            appendLine("redefine contains $CASE_COMPONENT: ${componentClassName(component)}")
            appendLine("redefine refers timeUnitMilliseconds: int = $timeUnitMilliseconds")
            serialize(verificationCase.expression, "propertyExpression")
        }
    }

    private fun inUnit(period: TimeSpecification): Int {
        val value = GammaUtils.evaluateInteger(period.value) ?: error("An orchestrating period is not a constant")
        return GammaTime.inUnit(value, period.unit, timeUnitMilliseconds)
    }

    private fun IndentingStringBuilder.serialize(
        expression: Expression,
        redefines: String,
    ) = when (expression) {
        is ArithmeticBinaryOperator -> serialize(expression, redefines)
        is ArithmeticUnaryOperator -> serialize(expression, redefines)
        is BooleanOperator -> serialize(expression, redefines)
        is TemporalOperator -> serialize(expression, redefines)
        is ComparisonOperator -> serialize(expression, redefines)
        is LiteralExpression -> serialize(expression, redefines)
        is NegationOperator -> serialize(expression, redefines)
        is StateReferenceExpression -> serialize(expression, redefines)
        is RaiseEventAct -> serialize(expression, redefines)
        is DirectReferenceExpression -> serializeVariableReference(expression, redefines)
        is VariableReferenceExpression -> serializeVariableReference(expression, redefines)
        is EventParameterReferenceExpression -> serialize(expression, redefines)
        is RecordAccessExpression -> serialize(expression, redefines)
        else -> error("Unknown type of expression: $expression")
    }

    private fun getOperatorName(operator: ArithmeticOp): String {
        return when (operator) {
            ArithmeticOp.ADD -> "PlusOperatorExpression"
            ArithmeticOp.SUB -> "MinusOperatorExpression"
            ArithmeticOp.MUL -> "MultiplyOperatorExpression"
            ArithmeticOp.DIV -> "DivideOperatorExpression"
        }
    }

    private fun getOperatorName(operator: UnaryOp): String {
        return when (operator) {
            UnaryOp.PLUS -> "UnaryPlusExpression"
            UnaryOp.MINUS -> "UnaryMinusExpression"
        }
    }

    private fun getOperatorName(operator: BooleanOp): String {
        return when (operator) {
            BooleanOp.AND -> "AndOperatorExpression"
            BooleanOp.OR -> "OrOperatorExpression"
        }
    }

    private fun getOperatorName(operator: ComparisonOp): String {
        return when (operator) {
            ComparisonOp.LESS -> "LessThanOperatorExpression"
            ComparisonOp.LESS_EQ -> "LessThanOrEqualsOperatorExpression"
            ComparisonOp.GREATER -> "GreaterThanOperatorExpression"
            ComparisonOp.GREATER_EQ -> "GreaterThanOrEqualsOperatorExpression"
            ComparisonOp.EQ -> "EqualityOperatorExpression"
            ComparisonOp.NOT_EQ -> "InequalityOperatorExpression"
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: ArithmeticBinaryOperator,
        redefines: String,
    ) {
        serializeOperator(expression.left, expression.right, getOperatorName(expression.op), redefines)
    }

    private fun IndentingStringBuilder.serialize(
        expression: ArithmeticUnaryOperator,
        redefines: String,
    ) {
        serializeOperator(expression.body, getOperatorName(expression.op), redefines)
    }

    private fun IndentingStringBuilder.serialize(
        expression: BooleanOperator,
        redefines: String,
    ) {
        serializeOperator(expression.left, expression.right, getOperatorName(expression.op), redefines)
    }

    private fun IndentingStringBuilder.serialize(
        expression: TemporalOperator,
        redefines: String,
    ) {
        when (expression) {
            is AG -> serialize(expression, redefines)
            is EF -> serialize(expression, redefines)
            else -> error("Unknown type of temporal expression: $expression")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: AG,
        redefines: String,
    ) {
        serializeOperator(expression.body, "MustAlways", redefines)
    }

    private fun IndentingStringBuilder.serialize(
        expression: EF,
        redefines: String,
    ) {
        serializeOperator(expression.body, "Eventually", redefines)
    }

    private fun IndentingStringBuilder.serialize(
        expression: ComparisonOperator,
        redefines: String,
    ) {
        serializeOperator(expression.left, expression.right, getOperatorName(expression.op), redefines)
    }

    private fun IndentingStringBuilder.serializeOperator(
        left: Expression,
        right: Expression,
        name: String,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: $name") {
            serialize(left, "left")
            serialize(right, "right")
        }
    }

    private fun IndentingStringBuilder.serializeOperator(
        body: Expression,
        name: String,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: $name") {
            serialize(body, "body")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: LiteralExpression,
        redefines: String,
    ) {
        when (expression) {
            is LiteralInteger -> serialize(expression, redefines)
            is LiteralBoolean -> serialize(expression, redefines)
            else -> error(UnmappedGammaConstruct(expression, "the literal of type ${expression.eClass().name}", "is not supported"))
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: LiteralInteger,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: LiteralIntegerExpression") {
            appendLine("redefine refers value: int = ${expression.value}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: LiteralBoolean,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: LiteralBooleanExpression") {
            appendLine("redefine refers value: bool = ${expression.isValue}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: NegationOperator,
        redefines: String,
    ) {
        serializeOperator(expression.body, "UnaryNotExpression", redefines)
    }

    private fun IndentingStringBuilder.serialize(
        expression: StateReferenceExpression,
        redefines: String,
    ) {
        val path = instancePath(expression) + containmentPath(expression.state)
        appendIndent("redefine contains $redefines: IsStateActiveExpression") {
            appendLine("redefine refers state: State = ${path.joinToString(".")}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: RaiseEventAct,
        redefines: String,
    ) {
        val path = instancePath(expression) + markName(expression.port.name)
        appendIndent("redefine contains $redefines: IsEventRaisedExpression") {
            appendLine("redefine refers port: Port = ${path.joinToString(".")}")
            appendLine("redefine refers declaration: EventDeclaration = ${declarationReference(expression.event)}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: EventParameterReferenceExpression,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: ParameterExpression") {
            appendLine("redefine refers port: Port = ${memberReference(expression.port)}")
            appendLine("redefine refers declaration: ParameterDeclaration = ${declarationReference(expression.parameter)}")
        }
    }

    private fun IndentingStringBuilder.serialize(
        expression: RecordAccessExpression,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: ${accessClassName(expression.field)}") {
            serialize(expression.operand, "operand")
        }
    }

    private fun IndentingStringBuilder.serializeVariableReference(
        expression: DirectReferenceExpression,
        redefines: String,
    ) {
        appendIndent("redefine contains $redefines: VariableExpression") {
            appendLine("redefine refers variable: Variable = ${memberReference(expression.declaration)}")
        }
    }

    private fun IndentingStringBuilder.serializeVariableReference(
        expression: VariableReferenceExpression,
        redefines: String,
    ) {
        val path = instancePath(expression) + markName(expression.variable.name)
        appendIndent("redefine contains $redefines: VariableExpression") {
            appendLine("redefine refers variable: Variable = ${path.joinToString(".")}")
        }
    }

    private fun memberReference(member: NamedElement): String {
        val statechart = member.eContainer() as? StatechartDeclaration ?: return markName(member.name)
        val shadowed = EcoreUtil2.eAllContents(statechart).asSequence().any {
            (it is Region || it is StateNode) && it.name == member.name
        }
        if (!shadowed) {
            return markName(member.name)
        }
        return "(statechart as ${qualifiedClassName(statechart)}).${markName(member.name)}"
    }

    private fun instancePath(expression: InstanceElementExpression): List<String> {
        val path = mutableListOf(CASE_COMPONENT)
        if (isAsynchronousStatechart(GammaUtils.getTracedComponent(expression))) {
            path += WRAPPED_FEATURE
        }
        for (instance in GammaUtils.getInstancePath(expression)) {
            path += markName(instance.name)
            if (isAsynchronousStatechart(instance.component)) {
                path += WRAPPED_FEATURE
            }
        }
        return path
    }

    private fun isAsynchronousStatechart(component: ComponentDeclaration?): Boolean {
        return component is StatechartDeclaration && component.isAsynchronous
    }

    private fun containmentPath(element: EObject): List<String> {
        val path = mutableListOf<String>()
        var current = element
        while (current !is StatechartDeclaration) {
            path.add(0, markName((current as NamedElement).name))
            current = current.eContainer()
        }
        return path
    }

    private fun serializeInline(expression: Expression): String {
        val node = NodeModelUtils.getNode(expression)
        return NodeModelUtils.getTokenText(node)
    }

    companion object {
        private const val CASE_COMPONENT = "component"
        private const val SCHEDULING_CONSTRAINT = "scheduling"
        private const val PARAMETER_CLASS = "parameter"
        private const val VARIABLE_CLASS = "variable"
        private const val ACCESS_CLASS = "access"
        private const val EXECUTION_STEP = "execute_"
        private const val INPUT_HALF = "input"
        private const val OUTPUT_HALF = "output"
        private const val WRAPPED_FEATURE = "wrapped"
        private const val ADAPTER_CLASS = "adapter_"
        private const val INITIAL_STATE = "initial_"
        private const val EVENT_PASSING = "passing_"
        private const val CONTROL_SPECIFICATION = "control_"
        private const val DECLARATION_GLOBAL = "declaration_"
    }
}
