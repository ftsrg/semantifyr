// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

part def Lamp {
    exhibit state Behaviour {
        entry; then Off;
        state Off;
    }
}

part def Room {
    part lamp : Lamp;
}

verification def LampCanBeOff {
    subject room : Room;
    objective {
        verify requirement {
            require constraint { eventually(isStateActive(room.lamp.Behaviour.Off)) }
        }
    }
}
