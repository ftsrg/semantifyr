// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

private import ScalarValues::Integer;
private import ScalarValues::Boolean;

part def SiblingTransition {
    attribute entries : Integer := 0;
    attribute left : Boolean := false;

    exhibit state Behaviour {
        entry; then Outer;
        state Outer {
            entry assign entries := entries + 1;
            exit assign left := true;
            transition first start then First;
            state First;
            state Second;
            transition first First then Second;
        }
    }
}

verification def TransitionBetweenSubstatesDoesNotLeaveTheirState {
    subject system : SiblingTransition;
    objective {
        require constraint { mustAlways(not system.left) }
    }
}

verification def TransitionBetweenSubstatesDoesNotEnterTheirState {
    subject system : SiblingTransition;
    objective {
        require constraint { mustAlways(system.entries == 1) }
    }
}

verification def TransitionBetweenSubstatesFires {
    subject system : SiblingTransition;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Outer.Second)) }
    }
}

part def NestedDone {
    attribute left : Boolean := false;

    exhibit state Behaviour {
        entry; then Outer;
        state Outer {
            exit assign left := true;
            entry; then Inner;
            state Inner;
            transition first Inner then done;
        }
    }
}

verification def NestedStateReachingDoneStaysActive {
    subject system : NestedDone;
    objective {
        require constraint { mustAlways(isStateActive(system.Behaviour.Outer) and not system.left) }
    }
}

verification def NestedStateReachesDone {
    subject system : NestedDone;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Outer) and not isStateActive(system.Behaviour.Outer.Inner)) }
    }
}

part def TransitionBetweenComposites {
    attribute order : Integer := 0;

    exhibit state Behaviour {
        entry; then Source;
        state Source {
            exit assign order := order * 10 + 3;
            transition first start then Middle;
            state Middle {
                exit assign order := order * 10 + 2;
                transition first start then Inner;
                state Inner {
                    exit assign order := order * 10 + 1;
                }
                transition first Inner do assign order := order * 10 + 4 then Target.Nested;
            }
        }
        state Target {
            entry assign order := order * 10 + 5;
            transition first start then Initial;
            state Initial;
            state Nested {
                entry assign order := order * 10 + 6;
            }
        }
    }
}

verification def TransitionBetweenCompositesLeavesBottomUpAndEntersTopDown {
    subject system : TransitionBetweenComposites;
    objective {
        require constraint { mustAlways(not isStateActive(system.Behaviour.Target) or system.order == 123456) }
    }
}

verification def TransitionBetweenCompositesReachesItsTarget {
    subject system : TransitionBetweenComposites;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Target.Nested)) }
    }
}
