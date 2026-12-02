// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

package Signals {
    item def RequestCrossing;
    item def ShowWalk;

    port def CrossingPort {
        in item request : RequestCrossing;
        out item walk : ShowWalk;
    }
}
