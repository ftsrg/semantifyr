// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

package CrossStreetVerification {
    verification def CheckWalkEventuallyShown {
        subject system : SignalSystem::SignalSystem;
        objective {
            verify SystemRequirements::walkEventuallyShown;
        }
    }
}
