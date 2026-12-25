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
    attribute innerLeft : Boolean := false;
    attribute middleLeftAfterInner : Boolean := false;
    attribute sourceLeftAfterMiddle : Boolean := false;
    attribute effectAfterSource : Boolean := false;
    attribute targetEnteredAfterEffect : Boolean := false;
    attribute nestedEnteredAfterTarget : Boolean := false;

    exhibit state Behaviour {
        entry; then Source;
        state Source {
            exit assign sourceLeftAfterMiddle := middleLeftAfterInner;
            transition first start then Middle;
            state Middle {
                exit assign middleLeftAfterInner := innerLeft;
                transition first start then Inner;
                state Inner {
                    exit assign innerLeft := true;
                }
                transition first Inner do assign effectAfterSource := sourceLeftAfterMiddle then Target.Nested;
            }
        }
        state Target {
            entry assign targetEnteredAfterEffect := effectAfterSource;
            transition first start then Initial;
            state Initial;
            state Nested {
                entry assign nestedEnteredAfterTarget := targetEnteredAfterEffect;
            }
        }
    }
}

verification def TransitionBetweenCompositesLeavesBottomUpAndEntersTopDown {
    subject system : TransitionBetweenComposites;
    objective {
        require constraint { mustAlways(not isStateActive(system.Behaviour.Target) or system.nestedEnteredAfterTarget) }
    }
}

verification def TransitionBetweenCompositesReachesItsTarget {
    subject system : TransitionBetweenComposites;
    objective {
        require constraint { eventually(isStateActive(system.Behaviour.Target.Nested)) }
    }
}
