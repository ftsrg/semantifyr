// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

package SignalSystem {
    private import ScalarValues::Boolean;
    private import Signals::*;

    part def SignalSystem {
        port pedestrian : CrossingPort;
        attribute walkShown : Boolean := false;
        attribute allRed : Boolean := false;

        exhibit state behaviour {
            entry; then servingTraffic;

            state servingTraffic;
            transition onRequestCrossing first servingTraffic
                accept RequestCrossing via pedestrian
                if not allRed
                do assign allRed := true
                then clearingApproach;

            state clearingApproach;
            transition showWalk first clearingApproach
                do action {
                    assign walkShown := true;
                    send new ShowWalk() via pedestrian;
                }
                then servingPedestrians;

            state servingPedestrians;
        }
    }
}
