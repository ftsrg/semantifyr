// SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

private import ScalarValues::Integer;
private import ScalarValues::Boolean;
private import SI::s;

item def EventE;
item def EventF;
item def EventG;
item def MessageM;

port def PortE { in item e : EventE; }
port def PortFG { in item f : EventF; in item g : EventG; }
port def PortMOut { out item m : MessageM; }
port def PortEFOut { out item e : EventE; out item f : EventF; }
port def PortEOutFIn { out item e : EventE; in item f : EventF; }
port def PortEM { in item e : EventE; in item m : MessageM; }
port def PortEFGM { in item e : EventE; in item f : EventF; in item g : EventG; in item m : MessageM; }

part def EntryActionModel {
    attribute entered : Boolean := false;

    exhibit state Behaviour {
        state S1 {
            entry action { assign entered := true; }
        }
        transition first start then S1;
    }
}

verification def EntryActionFiresOnActivationTestCase {
    subject system : EntryActionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.entered == true) }
        }
    }
}

verification def EntryFlagAlwaysSetWhileStateIsActiveTestCase {
    subject system : EntryActionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.S1) and system.entered == false)) }
        }
    }
}

part def ExitActionModel {
    attribute exited : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state S1 {
            exit action { assign exited := true; }
        }
        state S2;
        transition first start then S1;
        transition first S1 accept : EventE via input then S2;
    }
}

verification def ExitActionFiresOnDeactivationTestCase {
    subject system : ExitActionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.exited == true) }
        }
    }
}

verification def ExitFlagAlwaysSetWhenSuccessorIsActiveTestCase {
    subject system : ExitActionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.S2) and system.exited == false)) }
        }
    }
}

part def TransitionDoActionModel {
    attribute actionFired : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state S1;
        state S2;
        transition first start then S1;
        transition
            first S1
            accept : EventE via input
            do action { assign actionFired := true; }
            then S2;
    }
}

verification def DoActionFiresOnTransitionTestCase {
    subject system : TransitionDoActionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.actionFired == true) }
        }
    }
}

verification def DoActionAlwaysFiredWhenTargetIsActiveTestCase {
    subject system : TransitionDoActionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.S2) and system.actionFired == false)) }
        }
    }
}

part def HierarchicalEntryModel {
    exhibit state Behaviour {
        state Outer {
            state Inner;
            transition first start then Inner;
        }
        transition first start then Outer;
    }
}

verification def CompositeEntryActivatesInitialSubstateTestCase {
    subject system : HierarchicalEntryModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Outer.Inner)) }
        }
    }
}

verification def CompositeActiveAlwaysImpliesSubstateActiveTestCase {
    subject system : HierarchicalEntryModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Outer) and not isStateActive(system.Behaviour.Outer.Inner))) }
        }
    }
}

part def HierarchicalExitModel {
    attribute outerExited : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state Outer {
            state S1;
            transition first start then S1;
            exit action { assign outerExited := true; }
        }
        state Done;
        transition first start then Outer;
        transition first Outer accept : EventE via input then Done;
    }
}

verification def CompositeExitReachesDoneStateTestCase {
    subject system : HierarchicalExitModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def CompositeExitFiresExitActionTestCase {
    subject system : HierarchicalExitModel;
    objective {
        verify requirement {
            require constraint { eventually(system.outerExited == true) }
        }
    }
}

verification def ExitActionAlwaysFiredWhenDoneIsActiveTestCase {
    subject system : HierarchicalExitModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Done) and system.outerExited == false)) }
        }
    }
}

part def TransitionPriorityModel {
    attribute innerFired : Boolean := false;
    attribute outerFired : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state Outer {
            state Inner;
            state InnerDone;
            transition first start then Inner;
            transition
                first Inner
                accept : EventE via input
                do action { assign innerFired := true; }
                then InnerDone;
        }
        state OuterDone;
        transition first start then Outer;
        transition
            first Outer
            accept : EventE via input
            do action { assign outerFired := true; }
            then OuterDone;
    }
}

verification def TransitionsHaveBottomUpPriorityTestCase {
    subject system : TransitionPriorityModel;
    objective {
        verify requirement {
            require constraint { eventually(system.innerFired == true) }
        }
    }
}

verification def InnerDoneReachableWithBottomUpPriorityTestCase {
    subject system : TransitionPriorityModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Outer.InnerDone)) }
        }
    }
}

verification def OuterTransitionFiresAfterInnerExhaustedTestCase {
    subject system : TransitionPriorityModel;
    objective {
        verify requirement {
            require constraint { eventually(system.outerFired == true) }
        }
    }
}

verification def OuterTransitionBlockedWhileInnerEnabledTestCase {
    subject system : TransitionPriorityModel;
    objective {
        verify requirement {
            require constraint {
                mustAlways(
                    not (isStateActive(system.Behaviour.Outer.Inner)
                         and system.outerFired == true)
                )
            }
        }
    }
}

verification def OuterDoneAlwaysImpliesInnerFiredFirstTestCase {
    subject system : TransitionPriorityModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.OuterDone) and system.innerFired == false)) }
        }
    }
}

part def TransitionChoiceModel {
    exhibit state Behaviour {
        entry; then S1;
        state S1;
        state S2;
        state S3;
        transition first S1 then S2;
        transition first S1 then S3;
    }
}

verification def FirstOfTwoEnabledTransitionsFiresTestCase {
    subject system : TransitionChoiceModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.S2)) }
        }
    }
}

verification def SecondOfTwoEnabledTransitionsFiresTestCase {
    subject system : TransitionChoiceModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.S3)) }
        }
    }
}

part def ParallelRegionsModel {
    port input : PortFG;

    exhibit state Behaviour parallel {
        state R1 {
            state A;
            state B;
            transition first start then A;
            transition first A accept : EventF via input then B;
        }
        state R2 {
            state C;
            state D;
            transition first start then C;
            transition first C accept : EventG via input then D;
        }
    }
}

verification def FirstParallelRegionAdvancesIndependentlyTestCase {
    subject system : ParallelRegionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.R1.B)) }
        }
    }
}

verification def SecondParallelRegionAdvancesIndependentlyTestCase {
    subject system : ParallelRegionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.R2.D)) }
        }
    }
}

verification def BothParallelRegionsCanAdvanceSimultaneouslyTestCase {
    subject system : ParallelRegionsModel;
    objective {
        verify requirement {
            require constraint {
                eventually(
                    isStateActive(system.Behaviour.R1.B)
                    and isStateActive(system.Behaviour.R2.D)
                )
            }
        }
    }
}

verification def RegionSubstatesAreMutuallyExclusiveTestCase {
    subject system : ParallelRegionsModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.R1.A) and isStateActive(system.Behaviour.R1.B))) }
        }
    }
}

part def TimeoutTransitionModel {
    exhibit state Behaviour {
        state Waiting;
        state Done;
        transition first start then Waiting;
        transition first Waiting accept after 2 [s] then Done;
    }
}

verification def TimeoutTransitionFiresAfterDelayTestCase {
    subject system : TimeoutTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def WaitingAndDoneAreMutuallyExclusiveTestCase {
    subject system : TimeoutTransitionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Waiting) and isStateActive(system.Behaviour.Done))) }
        }
    }
}

part def SimultaneousDeadlinesModel {
    part left : TimeoutTransitionModel;
    part right : TimeoutTransitionModel;
}

verification def SimultaneousDeadlinesFireInDifferentStepsTestCase {
    subject system : SimultaneousDeadlinesModel;
    objective {
        verify requirement {
            require constraint {
                eventually(
                    isStateActive(system.left.Behaviour.Done)
                    and isStateActive(system.right.Behaviour.Waiting)
                )
            }
        }
    }
}

part def TimeoutStartModel {
    exhibit state Behaviour parallel {
        state Short {
            entry; then Waiting;
            state Waiting;
            state Done;
            transition first Waiting accept after 1 [s] then Done;
        }
        state Long {
            entry; then Waiting;
            state Waiting;
            state Done;
            transition first Waiting accept after 2 [s] then Done;
        }
    }
}

verification def ShortTimeoutFiresBeforeLongTestCase {
    subject system : TimeoutStartModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Short.Done) and isStateActive(system.Behaviour.Long.Waiting)) }
        }
    }
}

verification def LongTimeoutNeverFiresBeforeShortTestCase {
    subject system : TimeoutStartModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Short.Waiting) and isStateActive(system.Behaviour.Long.Done))) }
        }
    }
}

part def GuardedTransitionModel {
    attribute counter : Integer := 0;

    exhibit state Behaviour {
        state Counting;
        state Done;
        transition first start then Counting;
        transition
            first Counting
            if counter < 3
            do action { assign counter := counter + 1; }
            then Counting;
        transition
            first Counting
            if counter >= 3
            then Done;
    }
}

verification def GuardConditionGatesTransitionTestCase {
    subject system : GuardedTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def GuardAccumulatesCounterTestCase {
    subject system : GuardedTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.counter >= 3) }
        }
    }
}

verification def DoneNotReachableBeforeGuardSatisfiedTestCase {
    subject system : GuardedTransitionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Done) and system.counter < 3)) }
        }
    }
}

part def SelfTransitionModel {
    attribute fired : Boolean := false;
    attribute exited : Boolean := false;

    exhibit state Behaviour {
        entry; then Working;
        state Working {
            exit assign exited := true;
        }
        transition first Working do assign fired := true then Working;
    }
}

verification def SelfTransitionFiresTestCase {
    subject system : SelfTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.fired) }
        }
    }
}

verification def SelfTransitionExitsItsStateTestCase {
    subject system : SelfTransitionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not system.fired or system.exited) }
        }
    }
}

part def SenderPartModel {
    port output : PortMOut;
    exhibit state Behaviour {
        state Idle;
        state Sent;
        transition first start then Idle;
        transition
            first Idle
            do action { send new MessageM() via output; }
            then Sent;
    }
}

part def ReceiverPartModel {
    attribute received : Boolean := false;
    port input : ~PortMOut;
    exhibit state Behaviour {
        state Idle;
        state Got {
            entry action { assign received := true; }
        }
        transition first start then Idle;
        transition first Idle accept : MessageM via input then Got;
    }
}

part def InterfaceModel {
    part sender : SenderPartModel;
    part receiver : ReceiverPartModel;
    interface sender.output to receiver.input;
}

verification def InterfaceDeliversToReceiverTestCase {
    subject system : InterfaceModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.Got)) }
        }
    }
}

verification def ReceiverAttributeSetByDeliveredItemTestCase {
    subject system : InterfaceModel;
    objective {
        verify requirement {
            require constraint { eventually(system.receiver.received == true) }
        }
    }
}

verification def ReceivedFlagAlwaysSetWhenGotIsActiveTestCase {
    subject system : InterfaceModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.receiver.Behaviour.Got) and system.receiver.received == false)) }
        }
    }
}

part def SenderWithoutInterfaceModel {
    part sender : SenderPartModel;
}

verification def SendWithoutInterfaceCompletesTestCase {
    subject system : SenderWithoutInterfaceModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.sender.Behaviour.Sent)) }
        }
    }
}

part def CrossHierarchyTransitionModel {
    attribute middleExited : Boolean := false;
    attribute outerExited : Boolean := false;
    attribute otherEntered : Boolean := false;
    attribute deepEntered : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state Outer {
            state Middle {
                state Inner;
                transition first start then Inner;
                exit action { assign middleExited := true; }
            }
            transition first start then Middle;
            exit action { assign outerExited := true; }
        }
        state Other {
            state Deep {
                entry action { assign deepEntered := true; }
            }
            entry action { assign otherEntered := true; }
            transition first start then Deep;
        }
        transition first start then Outer;
        transition first Outer accept : EventE via input then Other;
    }
}

verification def ThreeLevelDeepInitialStateReachableTestCase {
    subject system : CrossHierarchyTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Outer.Middle.Inner)) }
        }
    }
}

verification def CrossHierarchyTransitionReachesTwoLevelDeepStateTestCase {
    subject system : CrossHierarchyTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Other.Deep)) }
        }
    }
}

verification def CrossHierarchyExitActionsFireAtAllLevelsTestCase {
    subject system : CrossHierarchyTransitionModel;
    objective {
        verify requirement {
            require constraint {
                eventually(system.middleExited == true and system.outerExited == true)
            }
        }
    }
}

verification def CrossHierarchyEntryActionsFireAtAllLevelsTestCase {
    subject system : CrossHierarchyTransitionModel;
    objective {
        verify requirement {
            require constraint {
                eventually(system.otherEntered == true and system.deepEntered == true)
            }
        }
    }
}

verification def OuterAndOtherAreMutuallyExclusiveTestCase {
    subject system : CrossHierarchyTransitionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Outer) and isStateActive(system.Behaviour.Other))) }
        }
    }
}

part def ExitActionOrderModel {
    attribute step : Integer := 0;
    attribute innerExitStep : Integer := 0;
    attribute middleExitStep : Integer := 0;
    attribute outerExitStep : Integer := 0;
    port input : PortE;

    exhibit state Behaviour {
        state Outer {
            state Middle {
                state Inner {
                    exit action { assign innerExitStep := step; assign step := step + 1; }
                }
                transition first start then Inner;
                exit action { assign middleExitStep := step; assign step := step + 1; }
            }
            transition first start then Middle;
            exit action { assign outerExitStep := step; assign step := step + 1; }
        }
        state Done;
        transition first start then Outer;
        transition first Outer accept : EventE via input then Done;
    }
}

verification def InnerExitActionFiresBeforeMiddleExitActionTestCase {
    subject system : ExitActionOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(system.innerExitStep < system.middleExitStep) }
        }
    }
}

verification def MiddleExitActionFiresBeforeOuterExitActionTestCase {
    subject system : ExitActionOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(system.middleExitStep < system.outerExitStep) }
        }
    }
}

verification def MiddleNeverExitsBeforeInnerTestCase {
    subject system : ExitActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (system.middleExitStep < system.innerExitStep)) }
        }
    }
}

verification def OuterNeverExitsBeforeMiddleTestCase {
    subject system : ExitActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (system.outerExitStep < system.middleExitStep)) }
        }
    }
}

part def EntryActionOrderModel {
    attribute step : Integer := 0;
    attribute targetEntryStep : Integer := 0;
    attribute middleEntryStep : Integer := 0;
    attribute innerEntryStep : Integer := 0;
    port input : PortE;

    exhibit state Behaviour {
        state Source;
        state Target {
            state Middle {
                state Inner {
                    entry action { assign innerEntryStep := step; assign step := step + 1; }
                }
                entry action { assign middleEntryStep := step; assign step := step + 1; }
                transition first start then Inner;
            }
            entry action { assign targetEntryStep := step; assign step := step + 1; }
            transition first start then Middle;
        }
        transition first start then Source;
        transition first Source accept : EventE via input then Target;
    }
}

verification def OutermostEntryActionFiresBeforeMiddleEntryActionTestCase {
    subject system : EntryActionOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(system.targetEntryStep < system.middleEntryStep) }
        }
    }
}

verification def MiddleEntryActionFiresBeforeInnermostEntryActionTestCase {
    subject system : EntryActionOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(system.middleEntryStep < system.innerEntryStep) }
        }
    }
}

verification def MiddleNeverEntersBeforeTargetTestCase {
    subject system : EntryActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (system.middleEntryStep < system.targetEntryStep)) }
        }
    }
}

verification def InnerNeverEntersBeforeMiddleTestCase {
    subject system : EntryActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (system.innerEntryStep < system.middleEntryStep)) }
        }
    }
}

part def ParallelStateExitModel {
    port input : PortE;

    exhibit state Behaviour {
        state Running parallel {
            state R1 {
                state R1On;
                transition first start then R1On;
            }
            state R2 {
                state R2On;
                transition first start then R2On;
            }
        }
        state Done;
        transition first start then Running;
        transition first Running accept : EventE via input then Done;
    }
}

verification def BothParallelRegionsActiveBeforeExitTestCase {
    subject system : ParallelStateExitModel;
    objective {
        verify requirement {
            require constraint {
                eventually(
                    isStateActive(system.Behaviour.Running.R1.R1On)
                    and isStateActive(system.Behaviour.Running.R2.R2On)
                )
            }
        }
    }
}

verification def ParallelStateCanBeExitedTestCase {
    subject system : ParallelStateExitModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def AllParallelRegionsDeactivatedOnExitTestCase {
    subject system : ParallelStateExitModel;
    objective {
        verify requirement {
            require constraint {
                mustAlways(
                    not (isStateActive(system.Behaviour.Done)
                         and isStateActive(system.Behaviour.Running.R1.R1On))
                )
            }
        }
    }
}

part def ParallelNestedInSequentialModel {
    port input : PortE;

    exhibit state Behaviour {
        state Outer {
            state Inner parallel {
                state P1 {
                    state P1A;
                    transition first start then P1A;
                }
                state P2 {
                    state P2A;
                    transition first start then P2A;
                }
            }
            transition first start then Inner;
        }
        state Done;
        transition first start then Outer;
        transition first Outer accept : EventE via input then Done;
    }
}

verification def ParallelRegionsActiveInsideSequentialStateTestCase {
    subject system : ParallelNestedInSequentialModel;
    objective {
        verify requirement {
            require constraint {
                eventually(
                    isStateActive(system.Behaviour.Outer.Inner.P1.P1A)
                    and isStateActive(system.Behaviour.Outer.Inner.P2.P2A)
                )
            }
        }
    }
}

verification def SequentialStateWithNestedParallelExitableTestCase {
    subject system : ParallelNestedInSequentialModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def DoneAndNestedParallelSubstatesAreMutuallyExclusiveTestCase {
    subject system : ParallelNestedInSequentialModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Done) and isStateActive(system.Behaviour.Outer.Inner.P1.P1A))) }
        }
    }
}

part def SpontaneousTransitionModel {
    attribute transitioned : Boolean := false;

    exhibit state Behaviour {
        state S1;
        state S2;
        transition first start then S1;
        transition
            first S1
            accept when true
            do action { assign transitioned := true; }
            then S2;
    }
}

verification def SpontaneousTransitionReachesTargetTestCase {
    subject system : SpontaneousTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.S2)) }
        }
    }
}

verification def SpontaneousTransitionDoActionFiresTestCase {
    subject system : SpontaneousTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.transitioned == true) }
        }
    }
}

verification def SpontaneousDoActionAlwaysFiredWhenTargetIsActiveTestCase {
    subject system : SpontaneousTransitionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.S2) and system.transitioned == false)) }
        }
    }
}

part def GuardedSpontaneousTransitionModel {
    attribute counter : Integer := 0;

    exhibit state Behaviour {
        state Incrementing;
        state Done;
        transition first start then Incrementing;
        transition
            first Incrementing
            accept when counter < 3
            do action { assign counter := counter + 1; }
            then Incrementing;
        transition
            first Incrementing
            accept when counter >= 3
            then Done;
    }
}

verification def GuardedSpontaneousTransitionReachesDoneTestCase {
    subject system : GuardedSpontaneousTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def GuardedSpontaneousCounterReachesThresholdTestCase {
    subject system : GuardedSpontaneousTransitionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.counter >= 3) }
        }
    }
}

verification def GuardedSpontaneousDoneNotReachableBeforeThresholdTestCase {
    subject system : GuardedSpontaneousTransitionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Done) and system.counter < 3)) }
        }
    }
}

part def PassingConditionModel {
    attribute counter : Integer := 0;

    exhibit state Behaviour parallel {
        state Counting {
            entry; then Running;
            state Running;
            transition first Running if counter < 2 do assign counter := counter + 1 then Running;
        }
        state Watching {
            entry; then Waiting;
            state Waiting;
            state Fired;
            transition first Waiting accept when counter == 1 if counter == 2 then Fired;
        }
    }
}

verification def GuardOpensAfterConditionPassedTestCase {
    subject system : PassingConditionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.counter == 2) }
        }
    }
}

verification def PassedConditionNeverFiresTestCase {
    subject system : PassingConditionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.Watching.Fired)) }
        }
    }
}

// A transition from a state inside one region of a parallel state to a state outside it leaves the whole parallel state, as the keep-alive timeouts of orion_protocol do.
part def ParallelStateRegionExitModel {
    attribute parallelExited : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state Running parallel {
            exit action { assign parallelExited := true; }
            state R1 {
                state A;
                transition first start then A;
                transition first A accept : EventE via input then Done;
            }
            state R2 {
                state C;
                transition first start then C;
            }
        }
        state Done;
        transition first start then Running;
    }
}

verification def RegionTransitionFiresParallelExitActionTestCase {
    subject system : ParallelStateRegionExitModel;
    objective {
        verify requirement {
            require constraint { eventually(system.parallelExited == true) }
        }
    }
}

verification def RegionTransitionLeavesEveryRegionTestCase {
    subject system : ParallelStateRegionExitModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Done) and isStateActive(system.Behaviour.Running.R2.C))) }
        }
    }
}

part def ParallelRegionExitActionModel {
    attribute regionExited : Boolean := false;
    attribute idleExited : Boolean := false;
    port input : PortE;

    exhibit state Behaviour {
        state Running parallel {
            state R1 {
                exit action { assign regionExited := true; }
                state A;
                transition first start then A;
            }
            state R2 {
                state C;
                transition first start then C;
            }
        }
        state Other {
            state Idle parallel {
                exit action { assign idleExited := true; }
                state R3 {
                    state E;
                    transition first start then E;
                }
            }
            state Busy;
            transition first start then Busy;
        }
        state Done;
        transition first start then Running;
        transition first Running accept : EventE via input then Other;
        transition first Other accept : EventE via input then Done;
    }
}

verification def RegionExitActionFiresWhenParallelStateExitsTestCase {
    subject system : ParallelRegionExitActionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.regionExited == true) }
        }
    }
}

verification def InactiveParallelStateExitActionNeverFiresTestCase {
    subject system : ParallelRegionExitActionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.idleExited == false) }
        }
    }
}

part def ExhibitedStateEntryActionModel {
    attribute entered : Boolean := false;
    attribute enteredBeforeS1 : Boolean := false;

    exhibit state Behaviour {
        entry action { assign entered := true; }
        state S1 {
            entry action { assign enteredBeforeS1 := entered; }
        }
        transition first start then S1;
    }
}

verification def ExhibitedStateEntryActionFiresTestCase {
    subject system : ExhibitedStateEntryActionModel;
    objective {
        verify requirement {
            require constraint { eventually(system.entered == true) }
        }
    }
}

verification def ExhibitedStateEntryActionPrecedesSubstateTestCase {
    subject system : ExhibitedStateEntryActionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.S1) or system.enteredBeforeS1) }
        }
    }
}

part def ParallelExitOrderModel {
    attribute order : Integer := 0;
    port input : PortE;

    exhibit state Behaviour {
        state Running parallel {
            exit action { assign order := order * 10 + 5; }
            state R1 {
                exit action { assign order := order * 10 + 2; }
                state A {
                    exit action { assign order := order * 10 + 1; }
                }
                transition first start then A;
                transition
                    first A
                    accept : EventE via input
                    do action { assign order := order * 10 + 6; }
                    then Done;
            }
            state R2 {
                exit action { assign order := order * 10 + 4; }
                state C {
                    exit action { assign order := order * 10 + 3; }
                }
                transition first start then C;
            }
        }
        state Done {
            entry action { assign order := order * 10 + 7; }
        }
        transition first start then Running;
    }
}

verification def ParallelExitReachesDoneTestCase {
    subject system : ParallelExitOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Done)) }
        }
    }
}

verification def ParallelExitRunsExitsBeforeEffectTestCase {
    subject system : ParallelExitOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.Done) or system.order == 1234567) }
        }
    }
}

part def RegionEntryActionModel {
    attribute regionEntered : Boolean := false;

    exhibit state Behaviour {
        state Running parallel {
            state R1 {
                entry action { assign regionEntered := true; }
                state A;
                transition first start then A;
            }
            state R2 {
                state C;
                transition first start then C;
            }
        }
        transition first start then Running;
    }
}

verification def RegionEntryActionFiresTestCase {
    subject system : RegionEntryActionModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.regionEntered == true) }
        }
    }
}

part def SharedItemModel {
    port input : PortE;

    exhibit state Behaviour {
        state Running parallel {
            state R1 {
                state A;
                state B;
                transition first start then A;
                transition first A accept : EventE via input then B;
                transition first B then A;
            }
            state R2 {
                state C;
                state D;
                transition first start then C;
                transition first C accept : EventE via input then D;
                transition first D then C;
            }
        }
        transition first start then Running;
    }
}

verification def ItemFiresOneRegionPerStepTestCase {
    subject system : SharedItemModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Running.R1.B) and isStateActive(system.Behaviour.Running.R2.D))) }
        }
    }
}

verification def FirstRegionConsumesItemTestCase {
    subject system : SharedItemModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Running.R1.B)) }
        }
    }
}

verification def SecondRegionConsumesItemTestCase {
    subject system : SharedItemModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Running.R2.D)) }
        }
    }
}

part def CompetingRegionsModel {
    port input : PortE;

    exhibit state Behaviour parallel {
        state R1 {
            entry; then A;
            state A;
            state B;
            transition first A accept : EventE via input then B;
        }
        state R2 {
            entry; then C;
            state C;
            state D;
            transition first C accept : EventE via input then D;
        }
    }
}

verification def FirstRegionTakesItemBeforeSecondTestCase {
    subject system : CompetingRegionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.R1.B) and isStateActive(system.Behaviour.R2.C)) }
        }
    }
}

verification def SecondRegionTakesItemBeforeFirstTestCase {
    subject system : CompetingRegionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.R1.A) and isStateActive(system.Behaviour.R2.D)) }
        }
    }
}

part def RegionOrderModel {
    attribute written : Boolean := false;

    exhibit state Behaviour parallel {
        state R1 {
            entry; then A;
            state A;
            state B;
            transition first A do assign written := true then B;
        }
        state R2 {
            entry; then C;
            state C;
            state D;
            transition first C if written then D;
        }
    }
}

verification def LaterRegionReactsToEarlierRegionTestCase {
    subject system : RegionOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.R2.D)) }
        }
    }
}

verification def LaterRegionReactsInSameStepTestCase {
    subject system : RegionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.R1.B) and isStateActive(system.Behaviour.R2.C))) }
        }
    }
}

part def InitSenderModel {
    port output : PortMOut;

    exhibit state Behaviour {
        state Sending {
            entry action { send new MessageM() via output; }
        }
        transition first start then Sending;
    }
}

part def InitSendModel {
    part sender : InitSenderModel;
    part receiver : ReceiverPartModel;
    interface sender.output to receiver.input;
}

verification def InitSendArrivesTestCase {
    subject system : InitSendModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.Got)) }
        }
    }
}

part def LateReceiverModel {
    port input : ~PortMOut;

    exhibit state Behaviour {
        state Idle;
        state Waiting;
        state Ready;
        state Got;
        transition first start then Idle;
        transition first Idle then Waiting;
        transition first Waiting then Ready;
        transition first Ready accept : MessageM via input then Got;
    }
}

part def LateReceiverSystemModel {
    part sender : SenderPartModel;
    part receiver : LateReceiverModel;
    interface sender.output to receiver.input;
}

verification def UnacceptedItemIsDroppedTestCase {
    subject system : LateReceiverSystemModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.receiver.Behaviour.Got)) }
        }
    }
}

part def GuardedReceiverModel {
    attribute open : Boolean := false;
    port input : ~PortMOut;

    exhibit state Behaviour {
        state Waiting {
            state Closed;
            state Open;
            transition first start then Closed;
            transition first Closed do action { assign open := true; } then Open;
        }
        state Got;
        transition first start then Waiting;
        transition first Waiting accept : MessageM via input if open then Got;
    }
}

part def GuardedReceiverSystemModel {
    part sender : InitSenderModel;
    part receiver : GuardedReceiverModel;
    interface sender.output to receiver.input;
}

verification def GuardOpensWhileReceiverWaitsTestCase {
    subject system : GuardedReceiverSystemModel;
    objective {
        verify requirement {
            require constraint { eventually(system.receiver.open and isStateActive(system.receiver.Behaviour.Waiting)) }
        }
    }
}

verification def ItemArrivedBeforeGuardOpensIsDroppedTestCase {
    subject system : GuardedReceiverSystemModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.receiver.Behaviour.Got)) }
        }
    }
}

verification def ObjectiveConstraintReachableTestCase {
    subject system : EntryActionModel;
    objective {
        require constraint { eventually(system.entered == true) }
    }
}

verification def ObjectiveConstraintCheckedViolated {
    subject system : EntryActionModel;
    objective {
        require constraint { mustAlways(system.entered == false) }
    }
}

part def ExhibitedDoneModel {
    port input : PortE;
    attribute finished : Boolean := false;
    attribute exited : Boolean := false;

    exhibit state Behaviour {
        exit action { assign exited := true; }
        entry; then Running;
        state Running;
        transition first Running accept : EventE via input do assign finished := true then done;
    }
}

verification def ExhibitedStateActiveUntilDoneTestCase {
    subject system : ExhibitedDoneModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.finished or isStateActive(system.Behaviour)) }
        }
    }
}

verification def ExhibitedStateInactiveAfterDoneTestCase {
    subject system : ExhibitedDoneModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not system.finished or not isStateActive(system.Behaviour)) }
        }
    }
}

verification def ExhibitedStateReachesDoneTestCase {
    subject system : ExhibitedDoneModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour) == false) }
        }
    }
}

verification def ExhibitedStateExitActionRunsAtDoneTestCase {
    subject system : ExhibitedDoneModel;
    objective {
        verify requirement {
            require constraint { mustAlways(isStateActive(system.Behaviour) or system.exited) }
        }
    }
}

verification def ExhibitedStateStaysActiveViolated {
    subject system : ExhibitedDoneModel;
    objective {
        verify requirement {
            require constraint { mustAlways(isStateActive(system.Behaviour)) }
        }
    }
}

part def NestedDoneModel {
    exhibit state Behaviour {
        entry; then Nested;
        state Nested {
            entry; then Working;
            state Working;
            transition first Working then done;
        }
    }
}

verification def NestedStateReachesDoneTestCase {
    subject system : NestedDoneModel;
    objective {
        verify requirement {
            require constraint { eventually(not isStateActive(system.Behaviour.Nested.Working)) }
        }
    }
}

verification def NestedStateStaysActiveAfterDoneTestCase {
    subject system : NestedDoneModel;
    objective {
        verify requirement {
            require constraint { mustAlways(isStateActive(system.Behaviour.Nested)) }
        }
    }
}

part def CrossRegionEntryModel {
    port input : PortE;
    attribute order : Integer := 0;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Running parallel {
            entry assign order := order * 10 + 1;
            state Left {
                entry assign order := order * 10 + 4;
                transition first start then Initial;
                state Initial {
                    entry assign order := order * 10 + 9;
                }
                state Target {
                    entry assign order := order * 10 + 5;
                }
            }
            state Right {
                entry assign order := order * 10 + 2;
                transition first start then Sibling;
                state Sibling {
                    entry assign order := order * 10 + 3;
                }
            }
        }
        transition first Idle accept : EventE via input then Running.Left.Target;
    }
}

verification def CrossRegionEntryReachesTargetTestCase {
    subject system : CrossRegionEntryModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Running.Left.Target)) }
        }
    }
}

verification def CrossRegionEntryEntersSiblingRegionTestCase {
    subject system : CrossRegionEntryModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.Running.Left.Target) or isStateActive(system.Behaviour.Running.Right.Sibling)) }
        }
    }
}

verification def CrossRegionEntryRunsEntriesInOrderTestCase {
    subject system : CrossRegionEntryModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.Running.Left.Target) or system.order == 12345) }
        }
    }
}

verification def CrossRegionEntryInitialDescentViolated {
    subject system : CrossRegionEntryModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.Running.Left.Target) or system.order == 12495) }
        }
    }
}

part def DerivedAttributeModel {
    attribute counter : Integer := 0;
    attribute doubled : Integer = counter * 2;

    exhibit state Behaviour {
        entry; then Counting;
        state Counting;
        transition first Counting if counter < 3 do assign counter := counter + 1 then Counting;
    }
}

verification def DerivedAttributeFollowsItsExpressionTestCase {
    subject system : DerivedAttributeModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.doubled == system.counter * 2) }
        }
    }
}

verification def DerivedAttributeChangesTestCase {
    subject system : DerivedAttributeModel;
    objective {
        verify requirement {
            require constraint { eventually(system.doubled == 6) }
        }
    }
}

verification def DerivedAttributeConstantViolated {
    subject system : DerivedAttributeModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.doubled == 0) }
        }
    }
}

part def UnvaluedAttributeModel {
    attribute level : Integer;
    attribute flag : Boolean;
    attribute initial : Integer := 7;
}

verification def UnvaluedAttributeMayStartAboveZeroTestCase {
    subject system : UnvaluedAttributeModel;
    objective {
        verify requirement {
            require constraint { eventually(system.level > 0) }
        }
    }
}

verification def UnvaluedAttributeMayStartBelowZeroTestCase {
    subject system : UnvaluedAttributeModel;
    objective {
        verify requirement {
            require constraint { eventually(system.level < 0) }
        }
    }
}

verification def UnvaluedBooleanMayStartTrueTestCase {
    subject system : UnvaluedAttributeModel;
    objective {
        verify requirement {
            require constraint { eventually(system.flag == true) }
        }
    }
}

verification def UnvaluedBooleanMayStartFalseTestCase {
    subject system : UnvaluedAttributeModel;
    objective {
        verify requirement {
            require constraint { eventually(system.flag == false) }
        }
    }
}

verification def InitialValueHoldsViolated {
    subject system : UnvaluedAttributeModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.initial == 8) }
        }
    }
}

part def IncrementModel {
    attribute level : Integer;
    attribute before : Integer := 0;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Incremented;
        transition first Idle do action { assign before := level; then assign level := level + 1; } then Incremented;
    }
}

verification def AnyIntegerIsIncrementedTestCase {
    subject system : IncrementModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Incremented)) }
        }
    }
}

verification def IncrementedIntegerIsLargerTestCase {
    subject system : IncrementModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Behaviour.Incremented) or system.level > system.before) }
        }
    }
}

part def DoubleSenderModel {
    port output : PortEFOut;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Sent {
            entry send new EventF() via output;
        }
        transition first Idle do action { send new EventE() via output; } then Sent;
    }
}

part def SlotReceiverModel {
    port input : ~PortEFOut;

    exhibit state Behaviour {
        entry; then Waiting;
        state Waiting;
        state GotE;
        state GotF;
        transition first Waiting accept : EventE via input then GotE;
        transition first Waiting accept : EventF via input then GotF;
    }
}

part def LastWinsModel {
    part sender : DoubleSenderModel;
    part receiver : SlotReceiverModel;
    interface sender.output to receiver.input;
}

verification def LastItemOnOneSlotIsAcceptedTestCase {
    subject system : LastWinsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.GotF)) }
        }
    }
}

verification def EarlierItemOnOneSlotIsNeverAcceptedTestCase {
    subject system : LastWinsModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.receiver.Behaviour.GotE)) }
        }
    }
}

part def TargetTransitionSourceModel {
    port input : PortE;
    attribute visitedSecond : Boolean := false;
    attribute visitedThird : Boolean := false;

    exhibit state Behaviour {
        entry; then Outer;
        state Outer {
            entry; then First;
            state First;
            accept : EventE via input then Second;
            state Second {
                entry assign visitedSecond := true;
            }
            accept : EventE via input then Third;
            state Third {
                entry assign visitedThird := true;
            }
        }
    }
}

verification def TargetTransitionLeavesPreviousStateTestCase {
    subject system : TargetTransitionSourceModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.Behaviour.Outer.Third) and system.visitedSecond == false)) }
        }
    }
}

verification def TargetTransitionLeavesLaterStateUnreachable {
    subject system : TargetTransitionSourceModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Outer.Second) and system.visitedThird) }
        }
    }
}

part def EntryTransitionsModel {
    attribute isInitOff : Boolean := false;

    exhibit state Behaviour {
        entry; then Device;
        state Device {
            entry;
            if isInitOff then Off;
            if not isInitOff then On;
            state Off;
            state On;
        }
    }
}

verification def EntryTransitionsEnterOpenGuardTestCase {
    subject system : EntryTransitionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Device.On)) }
        }
    }
}

verification def EntryTransitionsEnterClosedGuardUnreachable {
    subject system : EntryTransitionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Device.Off)) }
        }
    }
}

part def OpenEntryTransitionsModel {
    attribute isInitOn : Boolean := true;

    exhibit state Behaviour {
        entry; then Device;
        state Device {
            entry;
            if isInitOn then On;
            if isInitOn then Standby;
            state On;
            state Standby;
        }
    }
}

verification def EntryTransitionsEnterFirstOpenGuardTestCase {
    subject system : OpenEntryTransitionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Device.On)) }
        }
    }
}

verification def EntryTransitionsEnterSecondOpenGuardTestCase {
    subject system : OpenEntryTransitionsModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Behaviour.Device.Standby)) }
        }
    }
}

part def ActionOrderModel {
    attribute successionOrder : Integer := 0;
    attribute nestedOrder : Integer := 0;
    attribute declarationOrder : Integer := 0;

    exhibit state Behaviour {
        entry; then Running;
        state Running {
            entry action {
                action successions {
                    action last assign successionOrder := successionOrder * 10 + 3;
                    first middle then last;
                    first last then done;
                    action middle assign successionOrder := successionOrder * 10 + 2;
                    first foremost then middle;
                    action foremost assign successionOrder := successionOrder * 10 + 1;
                    first start then foremost;
                }
                action nested {
                    action later assign nestedOrder := nestedOrder * 10 + 3;
                    action sooner {
                        action one assign nestedOrder := nestedOrder * 10 + 1;
                        action two assign nestedOrder := nestedOrder * 10 + 2;
                    }
                    first sooner.one then later;
                }
                action declarations {
                    action following assign declarationOrder := declarationOrder * 10 + 4;
                    action one assign declarationOrder := declarationOrder * 10 + 1;
                    action two assign declarationOrder := declarationOrder * 10 + 2;
                    action three assign declarationOrder := declarationOrder * 10 + 3;
                    first two then following;
                }
            }
        }
    }
}

verification def SuccessionsOrderActionsTestCase {
    subject system : ActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.successionOrder == 123) }
        }
    }
}

verification def SuccessionToNestedActionOrdersItsActionTestCase {
    subject system : ActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.nestedOrder == 123) }
        }
    }
}

verification def ActionsOfOneRankRunInDeclarationOrderTestCase {
    subject system : ActionOrderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.declarationOrder == 1234) }
        }
    }
}

verification def OrderedActionsCompleteTestCase {
    subject system : ActionOrderModel;
    objective {
        verify requirement {
            require constraint { eventually(system.successionOrder == 123 and system.nestedOrder == 123 and system.declarationOrder == 1234) }
        }
    }
}

part def PlainStateModel {
    state Supervising {
        entry; then Watching;
        state Watching;
    }
}

part def ExhibitingStateModel :> PlainStateModel {
    exhibit state Working {
        entry; then Busy;
        state Busy;
    }
}

verification def PlainStateIsPerformedWhereNoneIsExhibitedTestCase {
    subject system : PlainStateModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Supervising.Watching)) }
        }
    }
}

verification def ExhibitedStateIsPerformedBesideInheritedPlainStateTestCase {
    subject system : ExhibitingStateModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.Working.Busy)) }
        }
    }
}

verification def PlainStateBesideExhibitedStateIsNeverActiveTestCase {
    subject system : ExhibitingStateModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.Supervising) and not isStateActive(system.Supervising.Watching)) }
        }
    }
}

part def AttributeValueModel {
    attribute counter : Integer default := 1;
    attribute doubled : Integer default counter * 2;

    exhibit state Behaviour {
        entry; then Counting;
        state Counting;
        transition first Counting if counter < 3 do assign counter := counter + 1 then Counting;
    }
}

verification def DefaultValueHoldsForGoodTestCase {
    subject system : AttributeValueModel;
    objective {
        verify requirement {
            require constraint { mustAlways(system.doubled == system.counter * 2) }
        }
    }
}

verification def DefaultInitialValueChangesTestCase {
    subject system : AttributeValueModel;
    objective {
        verify requirement {
            require constraint { eventually(system.counter == 3 and system.doubled == 6) }
        }
    }
}

part def ToggleModel {
    attribute on : Boolean := false;

    exhibit state Behaviour {
        entry; then Toggling;
        state Toggling;
        transition first Toggling do assign on := not on then Toggling;
    }
}

verification def ConstraintWithoutTemporalOperatorHoldsAlwaysTestCase {
    subject system : ToggleModel;
    objective {
        verify requirement {
            require constraint { system.on or not system.on }
        }
    }
}

verification def ConstraintWithoutTemporalOperatorFailsLaterViolated {
    subject system : ToggleModel;
    objective {
        verify requirement {
            require constraint { system.on == false }
        }
    }
}

verification def NegatedConstraintWithoutTemporalOperatorFailsLaterViolated {
    subject system : ToggleModel;
    objective {
        verify requirement {
            require constraint { not system.on }
        }
    }
}

part def RequesterModel {
    port server : PortEOutFIn;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Waiting;
        state Answered;
        transition first Idle do send new EventE() via server then Waiting;
        transition first Waiting accept : EventF via server then Answered;
    }
}

part def ResponderModel {
    port client : ~PortEOutFIn;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Served;
        transition first Idle accept : EventE via client do send new EventF() via client then Served;
    }
}

part def RequestResponseModel {
    part requester : RequesterModel;
    part responder : ResponderModel;
    interface requester.server to responder.client;
}

verification def ItemFromSecondEndArrivesAtFirstTestCase {
    subject system : RequestResponseModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.requester.Behaviour.Answered)) }
        }
    }
}

verification def ItemFromSecondEndFollowsItemFromFirstTestCase {
    subject system : RequestResponseModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.requester.Behaviour.Answered) and isStateActive(system.responder.Behaviour.Idle))) }
        }
    }
}

part def LeavingSenderModel {
    port output : PortMOut;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Sent;
        state Left;
        transition first Idle do send new MessageM() via output then Sent;
        transition first Sent then Left;
    }
}

part def TwoReceiversModel {
    part sender : LeavingSenderModel;
    part receiverOne : ReceiverPartModel;
    part receiverTwo : ReceiverPartModel;
    interface sender.output to receiverOne.input;
    interface receiverTwo.input to sender.output;
}

verification def ItemReachesFirstOfTwoReceiversTestCase {
    subject system : TwoReceiversModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiverOne.Behaviour.Got)) }
        }
    }
}

verification def ItemReachesSecondOfTwoReceiversTestCase {
    subject system : TwoReceiversModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiverTwo.Behaviour.Got)) }
        }
    }
}

verification def ItemNeverReachesBothReceiversTestCase {
    subject system : TwoReceiversModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.receiverOne.Behaviour.Got) and isStateActive(system.receiverTwo.Behaviour.Got))) }
        }
    }
}

verification def ItemAlwaysReachesOneReceiverTestCase {
    subject system : TwoReceiversModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.sender.Behaviour.Left) or isStateActive(system.receiverOne.Behaviour.Got) or isStateActive(system.receiverTwo.Behaviour.Got)) }
        }
    }
}

part def UnitModel {
    port output : PortMOut;
    port input : ~PortMOut;
    part sender : LeavingSenderModel;
    part receiver : ReceiverPartModel;
    bind output = sender.output;
    bind input = receiver.input;
    interface sender.output to receiver.input;
}

part def InnerAndOuterReceiverModel {
    part unit : UnitModel;
    part receiver : ReceiverPartModel;
    interface unit.output to receiver.input;
}

verification def ItemReachesInnerReceiverTestCase {
    subject system : InnerAndOuterReceiverModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.unit.receiver.Behaviour.Got)) }
        }
    }
}

verification def ItemReachesOuterReceiverTestCase {
    subject system : InnerAndOuterReceiverModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.Got)) }
        }
    }
}

verification def ItemNeverReachesInnerAndOuterReceiverTestCase {
    subject system : InnerAndOuterReceiverModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not (isStateActive(system.unit.receiver.Behaviour.Got) and isStateActive(system.receiver.Behaviour.Got))) }
        }
    }
}

part def EitherItemReceiverModel {
    port input : PortEM;

    exhibit state Behaviour {
        entry; then Waiting;
        state Waiting;
        state GotE;
        state GotM;
        transition first Waiting accept : EventE via input then GotE;
        transition first Waiting accept : MessageM via input then GotM;
    }
}

part def TwoSendersModel {
    part requester : RequesterModel;
    part sender : SenderPartModel;
    part receiver : EitherItemReceiverModel;
    interface sender.output to receiver.input;
    interface requester.server to receiver.input;
}

verification def ItemOverLastInterfaceIsAcceptedTestCase {
    subject system : TwoSendersModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.GotE)) }
        }
    }
}

verification def ItemOverEarlierInterfaceIsNeverAcceptedTestCase {
    subject system : TwoSendersModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.receiver.Behaviour.GotM)) }
        }
    }
}

// the environment may put any item of the file, so the receiver accepts every one
part def EveryItemReceiverModel {
    port input : PortEFGM;

    exhibit state Behaviour parallel {
        state Receiving {
            entry; then Waiting;
            state Waiting;
            state Got;
            transition first Waiting accept : EventE via input then Got;
            transition first Waiting accept : EventF via input then Got;
            transition first Waiting accept : EventG via input then Got;
            transition first Waiting accept : MessageM via input then Got;
        }
        state Reacting {
            entry; then Fresh;
            state Fresh;
            state Reacted;
            transition first Fresh then Reacted;
        }
    }
}

part def BoundReceiverModel {
    port input : PortEFGM;
    part sender : InitSenderModel;
    part receiver : EveryItemReceiverModel;
    bind input = receiver.input;
    interface sender.output to receiver.input;
}

verification def ReceiverWithBoundPortReactsTestCase {
    subject system : BoundReceiverModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.Reacting.Reacted)) }
        }
    }
}

verification def EnvironmentKeepsDeliveredItemTestCase {
    subject system : BoundReceiverModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.receiver.Behaviour.Reacting.Reacted) or isStateActive(system.receiver.Behaviour.Receiving.Got)) }
        }
    }
}

part def InnerSenderModel {
    port output : PortEFOut;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Sent;
        transition first Idle do send new EventE() via output then Sent;
    }
}

part def InnerAndOuterSenderModel {
    port output : PortEFOut;
    part inner : InnerSenderModel;
    part receiver : SlotReceiverModel;
    bind output = inner.output;
    interface inner.output to receiver.input;

    exhibit state Behaviour {
        entry; then Idle;
        state Idle;
        state Sent;
        transition first Idle do send new EventF() via output then Sent;
    }
}

verification def ItemOfOuterPartIsAcceptedTestCase {
    subject system : InnerAndOuterSenderModel;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(system.receiver.Behaviour.GotF)) }
        }
    }
}

verification def ItemOfInnerPartIsNeverAcceptedTestCase {
    subject system : InnerAndOuterSenderModel;
    objective {
        verify requirement {
            require constraint { mustAlways(not isStateActive(system.receiver.Behaviour.GotE)) }
        }
    }
}
