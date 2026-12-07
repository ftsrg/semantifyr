/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.linking.impl.LinkingHelper;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.resource.impl.ResourceDescriptionsProvider;
import org.eclipse.xtext.util.Strings;
import org.eclipse.xtext.validation.Check;

public class GammaValidator extends AbstractGammaValidator {

    public static final String INVALID_FILE_CONTENT = "Gamma.INVALID_FILE_CONTENT";
    public static final String AMBIGUOUS_REFERENCE = "Gamma.AMBIGUOUS_REFERENCE";
    public static final String TRIGGERLESS_TRANSITION = "Gamma.TRIGGERLESS_TRANSITION";
    public static final String TIMEOUT_SET_TO_DIFFERENT_VALUES = "Gamma.TIMEOUT_SET_TO_DIFFERENT_VALUES";
    public static final String NON_POSITIVE_TIME = "Gamma.NON_POSITIVE_TIME";
    public static final String DUPLICATE_STATE_NAME = "Gamma.DUPLICATE_STATE_NAME";
    public static final String DUPLICATE_TRANSITION_ID = "Gamma.DUPLICATE_TRANSITION_ID";
    public static final String INDISTINGUISHABLE_TRANSITIONS = "Gamma.INDISTINGUISHABLE_TRANSITIONS";
    public static final String INEFFECTIVE_PRIORITY = "Gamma.INEFFECTIVE_PRIORITY";
    public static final String INVALID_TRACE_EVENT = "Gamma.INVALID_TRACE_EVENT";
    public static final String INNER_INPUT_EVENT = "Gamma.INNER_INPUT_EVENT";
    public static final String INVALID_TRACE_VALUE = "Gamma.INVALID_TRACE_VALUE";
    public static final String UNKNOWN_TRACE_TRANSITION = "Gamma.UNKNOWN_TRACE_TRANSITION";
    public static final String AMBIGUOUS_TRACE_TRANSITION = "Gamma.AMBIGUOUS_TRACE_TRANSITION";
    public static final String MESSAGE_IN_SEVERAL_QUEUES = "Gamma.MESSAGE_IN_SEVERAL_QUEUES";
    public static final String QUEUED_OUTPUT_EVENT = "Gamma.QUEUED_OUTPUT_EVENT";
    public static final String EQUAL_QUEUE_PRIORITIES = "Gamma.EQUAL_QUEUE_PRIORITIES";
    public static final String INVALID_COMPONENT_KIND = "Gamma.INVALID_COMPONENT_KIND";
    public static final String PORT_IN_CHANNEL_AND_BINDING = "Gamma.PORT_IN_CHANNEL_AND_BINDING";
    public static final String CHANNEL_ACROSS_INTERFACES = "Gamma.CHANNEL_ACROSS_INTERFACES";
    public static final String TRANSITION_BETWEEN_ORTHOGONAL_REGIONS = "Gamma.TRANSITION_BETWEEN_ORTHOGONAL_REGIONS";
    public static final String INITIAL_TRANSITION_TO_ANOTHER_REGION = "Gamma.INITIAL_TRANSITION_TO_ANOTHER_REGION";
    public static final String EVENT_PASSING_TARGET_KIND = "Gamma.EVENT_PASSING_TARGET_KIND";
    public static final String INCOMPATIBLE_EVENT_PASSING = "Gamma.INCOMPATIBLE_EVENT_PASSING";
    public static final String NEGATIVE_TIME = "Gamma.NEGATIVE_TIME";
    public static final String MAXIMUM_PERIOD_BELOW_MINIMUM = "Gamma.MAXIMUM_PERIOD_BELOW_MINIMUM";
    public static final String SEVERAL_SCHEDULING_CONSTRAINTS = "Gamma.SEVERAL_SCHEDULING_CONSTRAINTS";
    public static final String ASYNCHRONOUS_SCHEDULING_CONSTRAINT = "Gamma.ASYNCHRONOUS_SCHEDULING_CONSTRAINT";

    private static final String TRACE_FILE_EXTENSION = "get";

    @Inject
    private IQualifiedNameProvider qualifiedNameProvider;

    @Inject
    private IQualifiedNameConverter qualifiedNameConverter;

    @Inject
    private ResourceDescriptionsProvider resourceDescriptionsProvider;

    @Inject
    private LinkingHelper linkingHelper;

    @Check
    public void checkFileContent(GammaRoot gammaRoot) {
        var resource = gammaRoot.eResource();
        if (resource == null || resource.getURI() == null) {
            return;
        }
        var isTraceFile = TRACE_FILE_EXTENSION.equals(resource.getURI().fileExtension());
        if (isTraceFile && gammaRoot instanceof GammaModelPackage) {
            error(
                    "A .get file holds an execution trace",
                    gammaRoot,
                    GammaPackage.Literals.NAMED_ELEMENT__NAME,
                    INVALID_FILE_CONTENT);
        }
        if (!isTraceFile && gammaRoot instanceof ExecutionTrace) {
            error(
                    "An execution trace is a .get file of its own",
                    gammaRoot,
                    GammaPackage.Literals.NAMED_ELEMENT__NAME,
                    INVALID_FILE_CONTENT);
        }
    }

    @Check
    public void checkAmbiguousImport(EObject element) {
        if (!(EcoreUtil2.getRootContainer(element) instanceof GammaRoot gammaRoot)
                || gammaRoot.getImports().size() < 2) {
            return;
        }
        for (var reference : element.eClass().getEAllReferences()) {
            if (reference.isContainment()
                    || reference.isContainer()
                    || reference.isMany()
                    || reference == GammaPackage.Literals.IMPORT_STATEMENT__IMPORTED_PACKAGE) {
                continue;
            }
            if (!(element.eGet(reference, false) instanceof EObject target)
                    || target.eIsProxy()
                    || !(target.eContainer() instanceof GammaModelPackage targetPackage)
                    || targetPackage == gammaRoot) {
                continue;
            }
            var nodes = NodeModelUtils.findNodesForFeature(element, reference);
            if (nodes.isEmpty()) {
                continue;
            }
            var text = linkingHelper.getCrossRefNodeAsString(nodes.getFirst(), true);
            if (Strings.isEmpty(text)) {
                continue;
            }
            var candidates = getImportedCandidates(gammaRoot, reference, qualifiedNameConverter.toQualifiedName(text));
            if (candidates.size() < 2 || !candidates.contains(qualifiedNameProvider.getFullyQualifiedName(target))) {
                continue;
            }
            var names =
                    candidates.stream().map(qualifiedNameConverter::toString).toList();
            error(
                    "Ambiguous reference '%s': the imports declare %s".formatted(text, String.join(" and ", names)),
                    element,
                    reference,
                    AMBIGUOUS_REFERENCE);
        }
    }

    private LinkedHashSet<QualifiedName> getImportedCandidates(
            GammaRoot gammaRoot, EReference reference, QualifiedName name) {
        var index = resourceDescriptionsProvider.getResourceDescriptions(gammaRoot.eResource());
        var candidates = new LinkedHashSet<QualifiedName>();
        for (var importStatement : gammaRoot.getImports()) {
            var importedPackage = importStatement.getImportedPackage();
            if (importedPackage == null || importedPackage.eIsProxy()) {
                continue;
            }
            var importedName = qualifiedNameProvider.getFullyQualifiedName(importedPackage);
            for (var description :
                    index.getExportedObjects(reference.getEReferenceType(), importedName.append(name), false)) {
                candidates.add(description.getQualifiedName());
            }
        }
        return candidates;
    }

    @Check
    public void checkTriggerlessTransition(Transition transition) {
        // the validator base class declares its own State
        if (transition.getFrom() instanceof hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.State
                && transition.getTrigger() == null) {
            error(
                    "A transition leaving a state needs a trigger",
                    transition,
                    GammaPackage.Literals.TRANSITION__FROM,
                    TRIGGERLESS_TRANSITION);
        }
    }

    @Check
    public void checkTimeoutSetToOneValue(StatechartDeclaration statechart) {
        var settings = new LinkedHashMap<TimeoutDeclaration, List<SetTimeoutAction>>();
        for (var action : EcoreUtil2.getAllContentsOfType(statechart, SetTimeoutAction.class)) {
            if (action.getTimeout() != null && !action.getTimeout().eIsProxy()) {
                settings.computeIfAbsent(action.getTimeout(), ignored -> new ArrayList<>())
                        .add(action);
            }
        }
        for (var entry : settings.entrySet()) {
            var actions = entry.getValue();
            var first = actions.getFirst();
            var allEqual = actions.stream()
                    .allMatch(
                            it -> it.getUnit() == first.getUnit() && EcoreUtil.equals(it.getValue(), first.getValue()));
            if (allEqual) {
                continue;
            }
            for (var action : actions) {
                error(
                        "Timeout '" + entry.getKey().getName() + "' is set to different values",
                        action,
                        GammaPackage.Literals.SET_TIMEOUT_ACTION__TIMEOUT,
                        TIMEOUT_SET_TO_DIFFERENT_VALUES);
            }
        }
    }

    @Check
    public void checkMessageInOneQueue(AsynchronousAdapterDeclaration adapter) {
        var queuesByMessage = new LinkedHashMap<Object, List<MessageQueue>>();
        for (var queue : adapter.getMessageQueues()) {
            for (var passing : queue.getEventPassings()) {
                for (var message : storedMessages(passing.getSource())) {
                    var queues = queuesByMessage.computeIfAbsent(message, ignored -> new ArrayList<>());
                    if (!queues.contains(queue)) {
                        queues.add(queue);
                    }
                }
            }
        }
        for (var queues : queuesByMessage.values()) {
            if (queues.size() < 2) {
                continue;
            }
            for (var queue : queues) {
                error(
                        "A message is stored in more than one queue of adapter '" + adapter.getName() + "'",
                        queue,
                        GammaPackage.Literals.NAMED_ELEMENT__NAME,
                        MESSAGE_IN_SEVERAL_QUEUES);
            }
        }
    }

    private List<Object> storedMessages(MessageReference reference) {
        return switch (reference) {
            case ClockTickReference clockTick when clockTick.getClock() != null -> List.of(clockTick.getClock());
            case AnyPortEventReference anyPort ->
                GammaUtils.getInputEvents(anyPort.getPort()).stream()
                        .map(it -> (Object) List.of(anyPort.getPort(), it))
                        .toList();
            case PortEventReference portEvent -> List.of(List.of(portEvent.getPort(), portEvent.getEvent()));
            case null, default -> List.of();
        };
    }

    @Check
    public void checkQueuedEventIsAnInput(PortEventReference reference) {
        var port = reference.getPort();
        var event = reference.getEvent();
        if (port == null || port.eIsProxy() || event == null || event.eIsProxy()) {
            return;
        }
        if (!GammaUtils.isInputEvent(port, event)) {
            error(
                    "'" + event.getName() + "' is not an input event of port '" + port.getName() + "'",
                    GammaPackage.Literals.PORT_EVENT_REFERENCE__EVENT,
                    QUEUED_OUTPUT_EVENT);
        }
    }

    @Check
    public void checkQueuePrioritiesDiffer(AsynchronousAdapterDeclaration adapter) {
        for (var queue : adapter.getMessageQueues()) {
            var hasTwin = adapter.getMessageQueues().stream()
                    .anyMatch(other -> other != queue && other.getPriority() == queue.getPriority());
            if (hasTwin) {
                warning(
                        "Another queue of adapter '" + adapter.getName()
                                + "' has the same priority, the one declared first is served first",
                        queue,
                        GammaPackage.Literals.MESSAGE_QUEUE__PRIORITY,
                        EQUAL_QUEUE_PRIORITIES);
            }
        }
    }

    @Check
    public void checkComponentKind(ComponentInstance instance) {
        var component = instance.getComponent();
        if (component == null || component.eIsProxy()) {
            return;
        }
        var container = instance.eContainer();
        var asynchronousContainer = container instanceof AsynchronousCompositeComponentDeclaration
                || container instanceof ScheduledAsynchronousCompositeComponentDeclaration;
        var asynchronous = GammaUtils.isAsynchronous(component);
        if (asynchronousContainer && !asynchronous) {
            error(
                    "'" + component.getName() + "' is not an asynchronous component",
                    GammaPackage.Literals.COMPONENT_INSTANCE__COMPONENT,
                    INVALID_COMPONENT_KIND);
        }
        if (!asynchronousContainer && asynchronous) {
            error(
                    "'" + component.getName() + "' is an asynchronous component",
                    GammaPackage.Literals.COMPONENT_INSTANCE__COMPONENT,
                    INVALID_COMPONENT_KIND);
        }
    }

    @Check
    public void checkPortInChannelOrBinding(Channel channel) {
        if (!(channel.eContainer() instanceof CompositeComponentDeclaration composite)) {
            return;
        }
        var provided = channel.getProvidedPort();
        if (provided == null || provided.getPort() == null || !GammaUtils.isBroadcast(provided.getPort())) {
            checkEndNotBound(composite, provided, GammaPackage.Literals.CHANNEL__PROVIDED_PORT);
        }
        checkEndNotBound(composite, channel.getRequiredPort(), GammaPackage.Literals.CHANNEL__REQUIRED_PORT);
    }

    @Check
    public void checkEventPassing(EventPassing eventPassing) {
        var source = eventPassing.getSource();
        var target = eventPassing.getTarget();
        if (target == null) {
            return;
        }
        if (source instanceof AnyPortEventReference anySource) {
            if (!(target instanceof AnyPortEventReference anyTarget)) {
                error(
                        "An event passing from any event of a port needs any event of a port as its target",
                        GammaPackage.Literals.EVENT_PASSING__TARGET,
                        EVENT_PASSING_TARGET_KIND);
                return;
            }
            var sourcePort = anySource.getPort();
            var targetPort = anyTarget.getPort();
            if (sourcePort == null
                    || sourcePort.eIsProxy()
                    || sourcePort.getInterface() == null
                    || sourcePort.getInterface().eIsProxy()
                    || targetPort == null
                    || targetPort.eIsProxy()
                    || targetPort.getInterface() == null
                    || targetPort.getInterface().eIsProxy()) {
                return;
            }
            if (!haveCompatibleEvents(GammaUtils.getInputEvents(sourcePort), GammaUtils.getInputEvents(targetPort))) {
                error(
                        "An event passing from any event of a port needs ports whose input events have the same parameters",
                        GammaPackage.Literals.EVENT_PASSING__TARGET,
                        INCOMPATIBLE_EVENT_PASSING);
            }
        } else if (source instanceof PortEventReference eventSource) {
            if (!(target instanceof PortEventReference eventTarget)) {
                error(
                        "An event passing from an event needs an event as its target",
                        GammaPackage.Literals.EVENT_PASSING__TARGET,
                        EVENT_PASSING_TARGET_KIND);
                return;
            }
            var sourceEvent = eventSource.getEvent();
            var targetEvent = eventTarget.getEvent();
            if (sourceEvent == null || sourceEvent.eIsProxy() || targetEvent == null || targetEvent.eIsProxy()) {
                return;
            }
            if (!haveCompatibleParameters(sourceEvent, targetEvent)) {
                error(
                        "An event passing needs events with the same number and types of parameters",
                        GammaPackage.Literals.EVENT_PASSING__TARGET,
                        INCOMPATIBLE_EVENT_PASSING);
            }
        }
    }

    private boolean haveCompatibleEvents(List<EventDeclaration> sourceEvents, List<EventDeclaration> targetEvents) {
        if (sourceEvents.size() != targetEvents.size()) {
            return false;
        }
        for (var index = 0; index < sourceEvents.size(); index++) {
            if (!haveCompatibleParameters(sourceEvents.get(index), targetEvents.get(index))) {
                return false;
            }
        }
        return true;
    }

    private boolean haveCompatibleParameters(EventDeclaration source, EventDeclaration target) {
        var sourceParameters = source.getParameters();
        var targetParameters = target.getParameters();
        if (sourceParameters.size() != targetParameters.size()) {
            return false;
        }
        for (var index = 0; index < sourceParameters.size(); index++) {
            var sourceType = GammaUtils.resolveType(sourceParameters.get(index).getType());
            var targetType = GammaUtils.resolveType(targetParameters.get(index).getType());
            if (sourceType instanceof TypeReference || targetType instanceof TypeReference) {
                return true;
            }
            if (!isSameType(sourceType, targetType)) {
                return false;
            }
        }
        return true;
    }

    private boolean isSameType(Type source, Type target) {
        if (source instanceof RecordType || target instanceof RecordType) {
            return source == target;
        }
        return source != null && target != null && source.eClass() == target.eClass();
    }

    @Check
    public void checkTransitionRegions(Transition transition) {
        var from = transition.getFrom();
        var to = transition.getTo();
        if (from == null || to == null || from.eContainer() == null || to.eContainer() == null) {
            return;
        }
        if (from instanceof InitialState && from.eContainer() != to.eContainer()) {
            error(
                    "An initial transition has to lead to a state of its own region",
                    GammaPackage.Literals.TRANSITION__TO,
                    INITIAL_TRANSITION_TO_ANOTHER_REGION);
        }
        if (isBetweenOrthogonalRegions(from, to)) {
            error(
                    "A transition cannot lead between orthogonal regions",
                    GammaPackage.Literals.TRANSITION__TO,
                    TRANSITION_BETWEEN_ORTHOGONAL_REGIONS);
        }
    }

    private boolean isBetweenOrthogonalRegions(StateNode from, StateNode to) {
        var sourceAncestors = ancestors(from);
        var targetAncestors = ancestors(to);
        var commonRegion = targetAncestors.stream()
                .filter(it -> it instanceof Region && sourceAncestors.contains(it))
                .findFirst();
        if (commonRegion.isEmpty()) {
            return true;
        }
        var sourceIndex = sourceAncestors.indexOf(commonRegion.get()) - 1;
        var targetIndex = targetAncestors.indexOf(commonRegion.get()) - 1;
        EObject sourceSide = sourceIndex >= 0 ? sourceAncestors.get(sourceIndex) : from;
        EObject targetSide = targetIndex >= 0 ? targetAncestors.get(targetIndex) : to;
        return sourceSide == targetSide && sourceSide != from && targetSide != to;
    }

    private List<EObject> ancestors(StateNode stateNode) {
        var ancestors = new ArrayList<EObject>();
        var current = stateNode.eContainer();
        while (current != null && !(current instanceof StatechartDeclaration)) {
            ancestors.add(current);
            current = current.eContainer();
        }
        return ancestors;
    }

    @Check
    public void checkChannelInterfaces(Channel channel) {
        var provided = channel.getProvidedPort();
        var required = channel.getRequiredPort();
        if (provided == null || required == null) {
            return;
        }
        var providedPort = provided.getPort();
        var requiredPort = required.getPort();
        if (providedPort == null || providedPort.eIsProxy() || requiredPort == null || requiredPort.eIsProxy()) {
            return;
        }
        var providedInterface = providedPort.getInterface();
        var requiredInterface = requiredPort.getInterface();
        if (providedInterface == null
                || providedInterface.eIsProxy()
                || requiredInterface == null
                || requiredInterface.eIsProxy()) {
            return;
        }
        if (providedInterface != requiredInterface) {
            error(
                    "Ports connected with a channel must have the same interface, not '" + providedInterface.getName()
                            + "' and '" + requiredInterface.getName() + "'",
                    GammaPackage.Literals.CHANNEL__REQUIRED_PORT,
                    CHANNEL_ACROSS_INTERFACES);
        }
    }

    private void checkEndNotBound(
            CompositeComponentDeclaration composite, InstancePortReference end, EReference feature) {
        if (end == null || end.getInstance() == null || end.getPort() == null) {
            return;
        }
        var bound = composite.getBindings().stream().anyMatch(it -> {
            var boundPort = it.getBoundPort();
            return boundPort != null
                    && boundPort.getInstance() == end.getInstance()
                    && boundPort.getPort() == end.getPort();
        });
        if (bound) {
            error(
                    "A port of an instance can be included either in a channel or a port binding",
                    end.eContainer(),
                    feature,
                    PORT_IN_CHANNEL_AND_BINDING);
        }
    }

    @Check
    public void checkPositiveClockRate(ClockDeclaration clock) {
        var value = GammaUtils.evaluateInteger(clock.getValue());
        if (value != null && value <= 0) {
            error(
                    "A time value must be positive, it is " + value,
                    clock,
                    GammaPackage.Literals.CLOCK_DECLARATION__VALUE,
                    NON_POSITIVE_TIME);
        }
    }

    @Check
    public void checkPositiveTime(SetTimeoutAction action) {
        var value = GammaUtils.evaluateInteger(action.getValue());
        if (value != null && value <= 0) {
            error(
                    "A time value must be positive, it is " + value,
                    action,
                    GammaPackage.Literals.SET_TIMEOUT_ACTION__VALUE,
                    NON_POSITIVE_TIME);
        }
    }

    @Check
    public void checkSchedulingConstraints(ComponentDeclaration component) {
        var constraints = component.getSchedulingConstraints();
        if (GammaUtils.isAsynchronous(component)) {
            for (var constraint : constraints) {
                error(
                        "'" + component.getName()
                                + "' is an asynchronous component, which takes no scheduling constraint",
                        constraint,
                        null,
                        ASYNCHRONOUS_SCHEDULING_CONSTRAINT);
            }
            return;
        }
        for (var constraint : constraints.stream().skip(1).toList()) {
            error(
                    "'" + component.getName() + "' has more than one scheduling constraint",
                    constraint,
                    null,
                    SEVERAL_SCHEDULING_CONSTRAINTS);
        }
    }

    @Check
    public void checkPeriods(SchedulingConstraint constraint) {
        var minimum = checkNotNegative(constraint, GammaPackage.Literals.SCHEDULING_CONSTRAINT__MINIMUM_PERIOD);
        var maximum = checkNotNegative(constraint, GammaPackage.Literals.SCHEDULING_CONSTRAINT__MAXIMUM_PERIOD);
        if (minimum != null && maximum != null && maximum < minimum) {
            error(
                    "The maximum orchestrating period is below the minimum",
                    constraint,
                    GammaPackage.Literals.SCHEDULING_CONSTRAINT__MAXIMUM_PERIOD,
                    MAXIMUM_PERIOD_BELOW_MINIMUM);
        }
    }

    private Long checkNotNegative(SchedulingConstraint constraint, EReference feature) {
        if (!(constraint.eGet(feature) instanceof TimeSpecification period)) {
            return null;
        }
        var milliseconds = GammaUtils.evaluateMilliseconds(period);
        if (milliseconds != null && milliseconds < 0) {
            error(
                    "A period must not be negative, it is " + GammaUtils.evaluateInteger(period.getValue()),
                    constraint,
                    feature,
                    NEGATIVE_TIME);
        }
        return milliseconds;
    }

    @Check
    public void checkStateNameUniqueness(StatechartDeclaration statechart) {
        var states = new LinkedHashMap<String, List<hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.State>>();
        for (var state : GammaUtils.getAllStates(statechart)) {
            if (state.getName() != null) {
                states.computeIfAbsent(state.getName(), ignored -> new ArrayList<>())
                        .add(state);
            }
        }
        for (var entry : states.entrySet()) {
            if (entry.getValue().size() < 2) {
                continue;
            }
            for (var state : entry.getValue()) {
                error(
                        "Duplicate state name '" + entry.getKey() + "' in statechart '" + statechart.getName() + "'",
                        state,
                        GammaPackage.Literals.NAMED_ELEMENT__NAME,
                        DUPLICATE_STATE_NAME);
            }
        }
    }

    @Check
    public void checkTransitionIdUniqueness(StatechartDeclaration statechart) {
        var transitions = new LinkedHashMap<String, List<Transition>>();
        for (var transition : statechart.getTransitions()) {
            if (transition.getName() != null) {
                transitions
                        .computeIfAbsent(transition.getName(), ignored -> new ArrayList<>())
                        .add(transition);
            }
        }
        for (var entry : transitions.entrySet()) {
            if (entry.getValue().size() < 2) {
                continue;
            }
            for (var transition : entry.getValue()) {
                error(
                        "Duplicate transition id '" + entry.getKey() + "' in statechart '" + statechart.getName() + "'",
                        transition,
                        GammaPackage.Literals.NAMED_ELEMENT__NAME,
                        DUPLICATE_TRANSITION_ID);
            }
        }
    }

    @Check
    public void checkTransitionsDistinguishable(StatechartDeclaration statechart) {
        var transitions = statechart.getTransitions();
        for (var transition : transitions) {
            if (transition.getName() != null) {
                continue;
            }
            var hasTwin = transitions.stream()
                    .anyMatch(other -> other != transition
                            && other.getFrom() == transition.getFrom()
                            && other.getTo() == transition.getTo()
                            && GammaUtils.isSameTrigger(other.getTrigger(), transition.getTrigger()));
            if (hasTwin) {
                warning(
                        "Another transition shares this one's source, target and trigger, name it with @(id)",
                        transition,
                        GammaPackage.Literals.TRANSITION__FROM,
                        INDISTINGUISHABLE_TRANSITIONS);
            }
        }
    }

    @Check
    public void checkPriorityHasEffect(Transition transition) {
        var statechart = EcoreUtil2.getContainerOfType(transition, StatechartDeclaration.class);
        if (statechart == null || statechart.getTransitionPriority() == TransitionPriority.VALUE_BASED) {
            return;
        }
        if (transition.getPriority() != 0) {
            var setting = statechart.getTransitionPriority().getLiteral();
            warning(
                    "The transition priority of '" + statechart.getName() + "' is " + setting
                            + ", not value-based, so this priority has no effect",
                    transition,
                    GammaPackage.Literals.TRANSITION__PRIORITY,
                    INEFFECTIVE_PRIORITY);
        }
    }

    @Check
    public void checkRaiseEventAct(RaiseEventAct raiseEventAct) {
        var port = raiseEventAct.getPort();
        var event = raiseEventAct.getEvent();
        if (port == null || port.eIsProxy() || event == null || event.eIsProxy()) {
            return;
        }
        if (raiseEventAct.eContainingFeature() == GammaPackage.Literals.STEP__ACTS) {
            if (raiseEventAct.getInstance() != null) {
                error(
                        "An input is raised on a port of the traced component",
                        GammaPackage.Literals.INSTANCE_ELEMENT_EXPRESSION__INSTANCE,
                        INNER_INPUT_EVENT);
            } else if (!GammaUtils.isInputEvent(port, event)) {
                error(
                        "'" + event.getName() + "' is not an input event of port '" + port.getName() + "'",
                        GammaPackage.Literals.RAISE_EVENT_ACT__EVENT,
                        INVALID_TRACE_EVENT);
            }
        } else if (!GammaUtils.isOutputEvent(port, event)) {
            error(
                    "'" + event.getName() + "' is not an output event of port '" + port.getName() + "'",
                    GammaPackage.Literals.RAISE_EVENT_ACT__EVENT,
                    INVALID_TRACE_EVENT);
        }
    }

    @Check
    public void checkVariableValue(ComparisonOperator comparison) {
        if (!(comparison.getLeft() instanceof VariableReferenceExpression reference)
                || !(comparison.getRight() instanceof LiteralExpression
                        || comparison.getRight() instanceof ArithmeticUnaryOperator)) {
            return;
        }
        var variable = reference.getVariable();
        if (variable == null || variable.eIsProxy()) {
            return;
        }
        var type = GammaUtils.resolveType(variable.getType());
        var isBooleanValue = comparison.getRight() instanceof LiteralBoolean;
        if (isBooleanValue != (type instanceof BooleanType)) {
            error(
                    "The value does not match the type of '" + variable.getName() + "'",
                    GammaPackage.Literals.COMPARISON_OPERATOR__RIGHT,
                    INVALID_TRACE_VALUE);
        }
    }

    @Check
    public void checkFiredTransition(FiredTransitionExpression firedTransition) {
        var from = firedTransition.getFrom();
        var to = firedTransition.getTo();
        if (from == null || from.eIsProxy() || to == null || to.eIsProxy()) {
            return;
        }
        var transitions = GammaUtils.findTransitions(from, to, firedTransition.getTrigger());
        if (transitions.isEmpty()) {
            error(
                    "No transition from '" + from.getName() + "' to '" + to.getName() + "' matches",
                    GammaPackage.Literals.FIRED_TRANSITION_EXPRESSION__TO,
                    UNKNOWN_TRACE_TRANSITION);
        } else if (transitions.size() > 1) {
            error(
                    "More than one transition from '" + from.getName() + "' to '" + to.getName()
                            + "' matches, name the trigger or the transition",
                    GammaPackage.Literals.FIRED_TRANSITION_EXPRESSION__TO,
                    AMBIGUOUS_TRACE_TRANSITION);
        }
    }
}
