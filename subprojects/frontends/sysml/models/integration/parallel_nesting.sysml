// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

private import ScalarValues::Boolean;

item def Command;

port def CommandIn { in item command : Command; }

part def NestedParallelStates {
    port input : CommandIn;

    exhibit state Behaviour parallel {
        state Nested parallel {
            state First {
                entry; then Waiting;
                state Waiting;
                state Received;
                transition first Waiting accept : Command via input then Received;
            }
            state Second {
                entry; then Waiting;
                state Waiting;
                state Received;
                transition first Waiting accept : Command via input then Received;
            }
        }
        state Beside {
            entry; then Waiting;
            state Waiting;
            state Received;
            transition first Waiting accept : Command via input then Received;
        }
        state Steps {
            entry; then Start;
            state Start;
            state One;
            state Two;
            transition first Start then One;
            transition first One then Two;
        }
    }
}

verification def ItemFiresOneRegionAcrossNestedParallelStates {
    subject system : NestedParallelStates;
    objective {
        require constraint {
            mustAlways(not isStateActive(system.Behaviour.Steps.One)
                or (not (isStateActive(system.Behaviour.Nested.First.Received) and isStateActive(system.Behaviour.Nested.Second.Received))
                    and not (isStateActive(system.Behaviour.Nested.First.Received) and isStateActive(system.Behaviour.Beside.Received))
                    and not (isStateActive(system.Behaviour.Nested.Second.Received) and isStateActive(system.Behaviour.Beside.Received))))
        }
    }
}

verification def NestedParallelStateDefersTheItemToTheRegionBeside {
    subject system : NestedParallelStates;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Steps.One) and isStateActive(system.Behaviour.Beside.Received)) }
    }
}

verification def RegionsDeferTheItemToTheFirstNestedRegion {
    subject system : NestedParallelStates;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Steps.One) and isStateActive(system.Behaviour.Nested.First.Received)) }
    }
}

verification def RegionsDeferTheItemToTheSecondNestedRegion {
    subject system : NestedParallelStates;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Steps.One) and isStateActive(system.Behaviour.Nested.Second.Received)) }
    }
}

part def LeftParallelState {
    attribute firstLeft : Boolean := false;
    attribute secondLeft : Boolean := false;
    attribute runningLeftAfterRegions : Boolean := false;
    attribute effectAfterRunning : Boolean := false;
    attribute behaviourLeftAfterEffect : Boolean := false;

    exhibit state Behaviour {
        exit assign behaviourLeftAfterEffect := effectAfterRunning;
        entry; then Running;
        state Running parallel {
            exit assign runningLeftAfterRegions := firstLeft and secondLeft;
            state First {
                exit assign firstLeft := true;
                transition first start then Initial;
                state Initial;
            }
            state Second {
                exit assign secondLeft := true;
                transition first start then Idle;
                state Idle;
            }
        }
        transition first Running do assign effectAfterRunning := runningLeftAfterRegions then done;
    }
}

verification def ParallelStateIsLeftBeforeTheExhibitedStateAtDone {
    subject system : LeftParallelState;
    objective {
        require constraint { mustAlways(isStateActive(system.Behaviour) or system.behaviourLeftAfterEffect) }
    }
}

verification def ParallelStateIsLeftToDone {
    subject system : LeftParallelState;
    objective {
        require constraint { eventually(not isStateActive(system.Behaviour)) }
    }
}
