/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.transformation.xsts

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.transformation.WholeDelayLowering
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation

// Theta's bounded, IC3 and Horn configurations encode the transition as one formula, which unrolls no loop
open class ThetaMonolithicCapabilityChecker @Inject constructor(
    thetaDomainTransformer: ThetaDomainTransformer,
    wholeDelayLowering: WholeDelayLowering,
) : ThetaCapabilityChecker(thetaDomainTransformer, wholeDelayLowering) {

    override fun describeUnsupportedLoop(operation: ForOperation): String {
        return "for-operations"
    }
}
