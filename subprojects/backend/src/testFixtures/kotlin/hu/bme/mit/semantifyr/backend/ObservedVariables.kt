/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend

import hu.bme.mit.semantifyr.compiler.pipeline.context.TraceMap
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.PropertyObservation
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts

private object LoneInstanceTree : InstanceTree {
    override val rootInstance = Instance(OxstsFactory.createClassDeclaration(), null, this)
}

fun observing(inlinedOxsts: InlinedOxsts, vararg variables: String): TraceMap {
    return TraceMap(
        emptyMap(),
        variables.map { name ->
            PropertyObservation.Recorded(
                LoneInstanceTree.rootInstance,
                OxstsFactory.createPropertyDeclaration(),
                inlinedOxsts.variables.single {
                    it.name == name
                },
            )
        },
    )
}
