/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend

import hu.bme.mit.semantifyr.compiler.pipeline.context.TraceMap
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.PropertyObservation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Annotation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import org.eclipse.emf.ecore.EObject

class UnsupportedConstruct(
    val element: EObject,
    val description: String,
)

class ModelEncoding(
    val model: EncodedModel,
    val unsupported: List<UnsupportedConstruct>,
)

abstract class BackendCapabilityChecker {

    fun check(inlinedOxsts: InlinedOxsts, transitionCallTraces: TraceMap): List<UnsupportedConstruct> {
        val constructs = mutableListOf<UnsupportedConstruct>()
        val contents = inlinedOxsts.eAllContents()
        for (element in contents) {
            // no annotation argument reaches a backend model
            if (element is Annotation) {
                contents.prune()
                continue
            }
            describeUnsupported(element)?.let {
                constructs += UnsupportedConstruct(element, it)
            }
        }
        return constructs + checkModel(inlinedOxsts, transitionCallTraces)
    }

    // a refusal owed to an observed property alone leaves that property out instead of the model
    fun encode(inlinedOxsts: InlinedOxsts, traceMap: TraceMap): ModelEncoding {
        val whole = EncodedModel.whole(inlinedOxsts, traceMap)
        val unsupported = check(inlinedOxsts, traceMap)
        val observations = traceMap.recordedProperties
        if (unsupported.isEmpty() || observations.isEmpty()) {
            return ModelEncoding(whole, unsupported)
        }
        val unobserved = EncodedModel.observing(inlinedOxsts, traceMap, emptyList())
        val refused = check(unobserved)
        if (refused.isNotEmpty()) {
            return ModelEncoding(
                unobserved,
                refused.map {
                    UnsupportedConstruct(unobserved.originalOf(it.element), it.description)
                },
            )
        }
        val supported = supportedObservations(whole, emptyList(), observations)
        return ModelEncoding(EncodedModel.observing(inlinedOxsts, traceMap, supported), emptyList())
    }

    // halving finds a few unsupported observations among many with few checks
    private fun supportedObservations(
        model: EncodedModel,
        supported: List<PropertyObservation.Recorded>,
        candidates: List<PropertyObservation.Recorded>,
    ): List<PropertyObservation.Recorded> {
        if (check(EncodedModel.observing(model.inlinedOxsts, model.traceMap, supported + candidates)).isEmpty()) {
            return supported + candidates
        }
        if (candidates.size == 1) {
            return supported
        }
        val half = candidates.size / 2
        val first = supportedObservations(model, supported, candidates.take(half))
        return supportedObservations(model, first, candidates.drop(half))
    }

    private fun check(model: EncodedModel): List<UnsupportedConstruct> {
        return check(model.inlinedOxsts, model.traceMap)
    }

    protected abstract fun describeUnsupported(element: EObject): String?

    protected open fun checkModel(inlinedOxsts: InlinedOxsts, transitionCallTraces: TraceMap): List<UnsupportedConstruct> {
        return emptyList()
    }

    fun soundness(configured: SoundnessDirection, inlinedOxsts: InlinedOxsts): SoundnessDirection {
        return configured.throughLowering(loweringSoundness(inlinedOxsts))
    }

    protected open fun loweringSoundness(inlinedOxsts: InlinedOxsts): SoundnessDirection {
        return SoundnessDirection.Exact
    }
}
