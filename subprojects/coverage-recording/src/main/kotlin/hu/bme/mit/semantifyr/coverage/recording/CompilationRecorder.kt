/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.compiler.pipeline.CompilationObserver
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.coverage.BranchName
import hu.bme.mit.semantifyr.coverage.FeatureContent
import hu.bme.mit.semantifyr.coverage.FeaturePair
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RedefinableDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration

class CompilationRecorder(
    private val catalogue: LibraryCatalogue,
    private val redefinitionHandler: RedefinitionHandler,
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
) : CompilationObserver {

    val covered = linkedSetOf<String>()

    val featurePairs = linkedSetOf<FeaturePair>()

    val blocks = linkedSetOf<Block>()

    var isComplete = false
        private set

    private val inlined = mutableSetOf<TransitionDeclaration>()

    override fun instantiated(rootInstance: Instance, evaluatorProvider: CompileTimeExpressionEvaluatorProvider) {
        val values = InstanceValues(evaluatorProvider, domainMemberCollectionProvider)
        val referrers = referrersIn(rootInstance, values)
        for (instance in rootInstance.treeSequence()) {
            val filled = values.of(instance).filterValues {
                it.isNotEmpty()
            }.keys
            for (feature in filled + values.dataFeaturesWithValueOf(instance)) {
                coverFeature(feature)
            }
            val libraryClass = catalogue.libraryClassOf(instance.domain) ?: continue
            cover(catalogue.idOf(libraryClass))
            coverContents(instance, libraryClass, values, referrers)
        }
    }

    private fun cover(id: String?) {
        if (id != null) {
            covered += id
        }
    }

    private fun coverFeature(feature: FeatureDeclaration) {
        generateSequence<RedefinableDeclaration>(feature) {
            redefinitionHandler.getRedefinedDeclaration(it)
        }.forEach {
            cover(catalogue.idOf(it))
        }
    }

    private fun coverContents(
        instance: Instance,
        libraryClass: ClassDeclaration,
        values: InstanceValues,
        referrers: Map<FeatureDeclaration, Map<Instance, Int>>,
    ) {
        val classContents = catalogue.contentsOf(libraryClass) ?: return
        val contents = buildList {
            add(classContents.ownClass)
            for (measured in classContents.features) {
                add(contentOf(instance, measured, values))
            }
            for (measured in classContents.referringFeatures) {
                add(measured.contents[countContent(referrers.getValue(measured.feature)[instance] ?: 0)])
            }
            add(holderContentOf(instance, classContents.holders, values))
        }.filterNotNull()
        covered += contents
        for ((index, content) in contents.withIndex()) {
            for (other in contents.drop(index + 1)) {
                featurePairs += FeaturePair.of(content, other)
            }
        }
    }

    private fun referrersIn(root: Instance, values: InstanceValues): Map<FeatureDeclaration, Map<Instance, Int>> {
        return catalogue.referringFeatures.associate { measured ->
            measured.feature to root.treeSequence().flatMap {
                values.heldBy(it, measured.feature)
            }.groupingBy {
                it
            }.eachCount()
        }
    }

    private fun holderContentOf(
        instance: Instance,
        holders: Map<FeatureDeclaration, String>,
        values: InstanceValues,
    ): String? {
        val parent = instance.parent ?: return null
        return holders.entries.firstOrNull { (feature, _) ->
            instance in values.heldBy(parent, feature)
        }?.value
    }

    private fun contentOf(
        instance: Instance,
        measured: MeasuredFeature,
        values: InstanceValues,
    ): String? {
        val feature = values.resolve(instance, measured.feature) ?: return null
        val held = values.of(instance)[feature].orEmpty()
        if (FeatureContent.SEVERAL in measured.contents) {
            return measured.contents[countContent(held.size)]
        }
        if (held.isEmpty()) {
            return measured.contents[FeatureContent.NOTHING] ?: measured.contents[FeatureContent.NOT_REDEFINED]
        }
        if (FeatureContent.NOT_REDEFINED in measured.contents && catalogue.contains(feature)) {
            return measured.contents[FeatureContent.NOT_REDEFINED]
        }
        return measured.contents[catalogue.libraryClassOf(held.first().domain)?.let(catalogue::classNameOf)] ?: measured.contents[FeatureContent.INSTANCE] ?: measured.contents[FeatureContent.REDEFINED]
    }

    override fun transitionInlined(transition: TransitionDeclaration) {
        if (inlined.add(transition)) {
            cover(catalogue.idOf(transition))
            transition.branches.forEach(::coverBlocks)
        }
    }

    private fun coverBlocks(sequence: SequenceOperation?) {
        if (sequence == null) {
            return
        }
        for (block in catalogue.blocksCompiledWith(sequence)) {
            if (blocks.add(block)) {
                covered += block.operations
            }
        }
    }

    override fun propertyInlined(property: PropertyDeclaration) {
        cover(catalogue.idOf(property))
    }

    override fun conditionDecided(operation: InlineIfOperation, isTaken: Boolean) {
        val source = SourceLocation.originOf(operation) as InlineIfOperation
        val (branch, body) = if (isTaken) {
            BranchName.THEN to source.body
        } else {
            BranchName.ELSE to source.`else`
        }
        coverDecision(source, branch, body)
    }

    override fun loopUnrolled(operation: InlineForOperation, elementCount: Int) {
        val source = SourceLocation.originOf(operation) as InlineForOperation
        val body = if (elementCount == 0) {
            source.`else`
        } else {
            source.body
        }
        coverDecision(source, countContent(elementCount), body)
    }

    private fun coverDecision(
        source: Operation,
        branch: String,
        body: SequenceOperation?,
    ) {
        val operationId = catalogue.idOf(source) ?: return
        covered += branchId(operationId, branch)
        coverBlocks(body)
    }

    override fun compiled() {
        isComplete = true
    }
}
