// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

part def OneStateMachine {
    exhibit state Behaviour {
        state Running;
        transition first start then Running;
    }
}

part def TwoStateMachine {
    exhibit state Behaviour {
        state Running;
        transition first start then Running;
    }
    exhibit state Monitor {
        state Watching;
        transition first start then Watching;
    }
}

verification def OneExhibitedStateCase {
    subject system : OneStateMachine;
    objective {
        verify requirement {
            require constraint { mustAlways(isStateActive(system.Behaviour)) }
        }
    }
}

verification def TwoExhibitedStatesCase {
    subject system : TwoStateMachine;
    objective {
        verify requirement {
            require constraint { mustAlways(isStateActive(system.Behaviour)) }
        }
    }
}
