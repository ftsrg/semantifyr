/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.compiler.pipeline.CompilationObserver
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.coverage.Combination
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

    val combinations = linkedSetOf<Combination>()

    val blocks = linkedSetOf<Block>()

    var isComplete = false
        private set

    private val inlined = mutableSetOf<TransitionDeclaration>()

    override fun instantiated(context: InstantiatedCompilationContext, evaluatorProvider: CompileTimeExpressionEvaluatorProvider) {
        val values = InstanceValues(evaluatorProvider, domainMemberCollectionProvider)
        val referrers = referrersIn(context.rootInstance, values)
        for (instance in context.rootInstance.treeSequence()) {
            val filled = values.of(instance).filterValues {
                it.isNotEmpty()
            }.keys
            for (feature in filled + values.dataFeaturesWithValueOf(instance)) {
                coverFeature(feature)
            }
            val libraryClass = catalogue.libraryClassOf(instance.domain) ?: continue
            cover(catalogue.idOf(libraryClass))
            coverShapes(instance, libraryClass, values, referrers)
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

    private fun coverShapes(
        instance: Instance,
        libraryClass: ClassDeclaration,
        values: InstanceValues,
        referrers: Map<FeatureDeclaration, Map<Instance, Int>>,
    ) {
        val classShapes = catalogue.shapesOf(libraryClass) ?: return
        val shapes = buildList {
            add(classShapes.ownClass)
            for (shaped in classShapes.features) {
                add(shapeOf(instance, shaped, values))
            }
            for (shaped in classShapes.referringFeatures) {
                add(shaped.shapes[countShape(referrers.getValue(shaped.feature)[instance] ?: 0)])
            }
            add(holderShapeOf(instance, classShapes.holders, values))
        }.filterNotNull()
        covered += shapes
        for ((index, shape) in shapes.withIndex()) {
            for (other in shapes.drop(index + 1)) {
                combinations += Combination.of(shape, other)
            }
        }
    }

    private fun referrersIn(root: Instance, values: InstanceValues): Map<FeatureDeclaration, Map<Instance, Int>> {
        return catalogue.referringFeatures.associate { shaped ->
            shaped.feature to root.treeSequence().flatMap {
                values.heldBy(it, shaped.feature)
            }.groupingBy {
                it
            }.eachCount()
        }
    }

    private fun holderShapeOf(
        instance: Instance,
        holders: Map<FeatureDeclaration, String>,
        values: InstanceValues,
    ): String? {
        val parent = instance.parent ?: return null
        return holders.entries.firstOrNull { (feature, _) ->
            instance in values.heldBy(parent, feature)
        }?.value
    }

    private fun shapeOf(
        instance: Instance,
        shaped: ShapedFeature,
        values: InstanceValues,
    ): String? {
        val feature = values.resolve(instance, shaped.feature) ?: return null
        val held = values.of(instance)[feature].orEmpty()
        if (SEVERAL in shaped.shapes) {
            return shaped.shapes[countShape(held.size)]
        }
        if (held.isEmpty()) {
            return shaped.shapes[ABSENT] ?: shaped.shapes[DEFAULT]
        }
        if (DEFAULT in shaped.shapes && catalogue.contains(feature)) {
            return shaped.shapes[DEFAULT]
        }
        return shaped.shapes[catalogue.libraryClassOf(held.first().domain)?.let(catalogue::classNameOf)] ?: shaped.shapes[WRITTEN]
    }

    override fun transitionInlined(
        transition: TransitionDeclaration,
        container: Instance,
        body: Operation,
    ) {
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
                covered += block.statements
            }
        }
    }

    override fun propertyInlined(property: PropertyDeclaration) {
        cover(catalogue.idOf(property))
    }

    override fun conditionDecided(operation: InlineIfOperation, isTaken: Boolean) {
        val source = SourceLocation.originOf(operation) as InlineIfOperation
        val (branch, body) = if (isTaken) {
            THEN to source.body
        } else {
            ELSE to source.`else`
        }
        coverDecision(source, branch, body)
    }

    override fun loopUnrolled(operation: InlineForOperation, bodies: List<Operation>) {
        val source = SourceLocation.originOf(operation) as InlineForOperation
        val body = if (bodies.isEmpty()) {
            source.`else`
        } else {
            source.body
        }
        coverDecision(source, countShape(bodies.size), body)
    }

    private fun coverDecision(
        source: Operation,
        branch: String,
        body: SequenceOperation?,
    ) {
        val statement = catalogue.idOf(source) ?: return
        covered += branchId(statement, branch)
        coverBlocks(body)
    }

    override fun compiled() {
        isComplete = true
    }
}
