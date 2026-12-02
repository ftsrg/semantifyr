// SPDX-FileCopyrightText: 2026 The Semantifyr Authors
//
// SPDX-License-Identifier: EPL-2.0

package SystemRequirements {
    requirement walkEventuallyShown {
        subject system : SignalSystem::SignalSystem;
        require constraint {
            eventually(system.walkShown)
        }
    }
}
