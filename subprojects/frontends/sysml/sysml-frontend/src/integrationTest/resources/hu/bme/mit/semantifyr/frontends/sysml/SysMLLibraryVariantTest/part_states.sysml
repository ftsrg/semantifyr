// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

part def Monitor {
    state Supervising {
        entry; then Watching;
        state Watching;
    }
}

part def Worker :> Monitor {
    exhibit state Working {
        entry; then Busy;
        state Busy;
    }
}

part def Plant {
    part monitor : Monitor;
    part worker : Worker;
}

verification def PlainStateReached {
    subject plant : Plant;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(plant.monitor.Supervising.Watching)) }
        }
    }
}

verification def ExhibitedStateReached {
    subject plant : Plant;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(plant.worker.Working.Busy)) }
        }
    }
}
