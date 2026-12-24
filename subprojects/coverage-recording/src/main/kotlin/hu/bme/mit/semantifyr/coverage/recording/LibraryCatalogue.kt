/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.reader.LibraryResource
import hu.bme.mit.semantifyr.coverage.BranchName
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.FeatureContent
import hu.bme.mit.semantifyr.coverage.FeatureRelation
import hu.bme.mit.semantifyr.coverage.Library
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.LibraryFile
import hu.bme.mit.semantifyr.coverage.libraryFileOf
import hu.bme.mit.semantifyr.coverage.libraryOf
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineChoiceFor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration
import org.eclipse.emf.common.notify.impl.AdapterImpl
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.resource.Resource
import org.eclipse.emf.ecore.resource.ResourceSet
import org.eclipse.xtext.nodemodel.util.NodeModelUtils
import java.io.File
import java.net.URI
import java.nio.file.Path
import kotlin.io.path.Path

// with more classes or holders than this, the contents would repeat the coverage of classes and features
private const val MOST_CLASS_CONTENTS = 8

private const val MOST_NAME_LENGTH = 90

fun countContent(count: Int): String {
    return when (count) {
        0 -> FeatureContent.NONE
        1 -> FeatureContent.ONE
        else -> FeatureContent.SEVERAL
    }
}

// a failed assumption discards the whole step, so its operations run together or not at all
class Block(
    val transition: String,
    branch: String?,
    val operations: List<String>,
) {
    val elements = listOfNotNull(transition, branch) + operations
}

class MeasuredFeature(
    val feature: FeatureDeclaration,
    val contents: Map<String, String>,
)

class ClassFeatureContents(
    val ownClass: String?,
    val features: List<MeasuredFeature>,
    val referringFeatures: List<MeasuredFeature>,
    val holders: Map<FeatureDeclaration, String>,
) {
    val all = listOfNotNull(ownClass) + (features + referringFeatures).flatMap {
        it.contents.values
    } + holders.values
}

class LibraryCatalogue(
    val library: Library,
    private val ids: Map<EObject, String>,
    private val blocks: Map<SequenceOperation, Block>,
    private val classNames: Map<ClassDeclaration, String>,
    private val contentsOfClasses: Map<ClassDeclaration, ClassFeatureContents>,
    val referringFeatures: List<MeasuredFeature>,
) : AdapterImpl() {
    private val blocksOfTransitions = blocks.values.groupBy(Block::transition)

    val measuredElements: Set<EObject>
        get() {
            return ids.keys
        }

    fun contains(element: EObject): Boolean {
        return element in ids
    }

    fun idOf(element: EObject): String? {
        return ids[element]
    }

    fun operationsOf(transition: TransitionDeclaration): List<String> {
        return blocksOfTransitions[ids[transition]].orEmpty().flatMap(Block::operations)
    }

    fun blockOf(sequence: SequenceOperation): Block? {
        return blocks[sequence]
    }

    fun classNameOf(declaration: ClassDeclaration): String? {
        return classNames[declaration]
    }

    fun contentsOf(declaration: ClassDeclaration): ClassFeatureContents? {
        return contentsOfClasses[declaration]
    }

    fun libraryClassOf(domain: DomainDeclaration?): ClassDeclaration? {
        return when (domain) {
            is FeatureDeclaration -> libraryClassOf(domain.typeSpecification?.domain)
            is ClassDeclaration -> if (contains(domain)) {
                domain
            } else {
                domain.superTypes.firstNotNullOfOrNull {
                    libraryClassOf(it)
                }
            }
            else -> null
        }
    }

    fun blocksCompiledWith(sequence: SequenceOperation): List<Block> {
        return listOfNotNull(blocks[sequence]) + sequence.steps.flatMap {
            nestedSequences(it)
        }.flatMap {
            blocksCompiledWith(it)
        }
    }

    private fun nestedSequences(operation: Operation): List<SequenceOperation> {
        return when (operation) {
            is SequenceOperation -> listOf(operation)
            is IfOperation -> listOfNotNull(operation.body, operation.`else`)
            is ChoiceOperation -> operation.branches
            is ForOperation -> listOf(operation.body)
            else -> emptyList()
        }
    }
}

fun branchId(operation: String, branch: String): String {
    return "$operation=$branch"
}

class LibraryCatalogueProvider @Inject constructor(
    private val redefinitionHandler: RedefinitionHandler,
    private val inheritanceHandler: InheritanceHandler,
    private val oppositeHandler: OppositeHandler,
    private val expressionTypeEvaluatorProvider: ExpressionTypeEvaluatorProvider,
) {

    fun getCatalogue(resourceSet: ResourceSet): LibraryCatalogue {
        return resourceSet.eAdapters().firstNotNullOfOrNull {
            it as? LibraryCatalogue
        } ?: build(resourceSet).also {
            resourceSet.eAdapters() += it
        }
    }

    private fun build(resourceSet: ResourceSet): LibraryCatalogue {
        val folders = resourceSet.resources.mapNotNull {
            LibraryResource.libraryFolderOrNull(it)
        }.toSet()
        val paths = resourceSet.resources.filter {
            LibraryResource.libraryFolderOrNull(it) != null
        }.associateBy {
            pathOf(it)
        }
        val root = commonFolderOf(folders)
        val files = paths.keys.associateWith {
            libraryFileOf(root, it)
        }.toList().sortedBy { (_, file) ->
            file.path
        }
        val packages = files.flatMap { (path, file) ->
            paths.getValue(path).contents.filterIsInstance<OxstsModelPackage>().map {
                it to file.path
            }
        }
        return Cataloguing(packages).catalogue(
            files.map { (_, file) ->
                file
            },
        )
    }

    // toFileString() keeps the empty authority, which is no path on Windows, and Path.of(URI) refuses letters outside ASCII
    private fun pathOf(resource: Resource): Path {
        return File(URI(resource.uri.toString())).toPath().toAbsolutePath().normalize()
    }

    // named from the library's folder, so that every launcher names them alike
    private fun commonFolderOf(folders: Collection<Path>): Path {
        return folders.map {
            it.toAbsolutePath().normalize()
        }.reduceOrNull { common, folder ->
            generateSequence(common) {
                it.parent
            }.first {
                folder.startsWith(it)
            }
        } ?: Path("")
    }

    private inner class Cataloguing(
        private val packages: List<Pair<OxstsModelPackage, String>>,
    ) {
        private val elements = linkedMapOf<String, LibraryElement>()
        private val ids = mutableMapOf<EObject, String>()
        private val blocks = mutableMapOf<SequenceOperation, Block>()
        private val classNames = mutableMapOf<ClassDeclaration, String>()

        private val classes = packages.flatMap { (root, _) ->
            root.eAllOfType<ClassDeclaration>()
        }

        private val concreteClasses = classes.filter {
            !it.isAbstract
        }

        fun catalogue(files: List<LibraryFile>): LibraryCatalogue {
            for ((root, file) in packages) {
                for (element in root.eAllOfType<NamedElement>()) {
                    addDeclaration(root, element, file)
                }
            }
            for (alike in classes.groupBy(ClassDeclaration::getName).values) {
                alike.associateWithTo(classNames) {
                    if (alike.size == 1) {
                        it.name
                    } else {
                        ids.getValue(it)
                    }
                }
            }
            val features = packages.flatMap { (root, _) ->
                root.eAllOfType<FeatureDeclaration>()
            }.filter {
                val type = it.typeSpecification?.domain
                type is ClassDeclaration && type in ids && redefinitionHandler.getRedefinedDeclaration(it) !in ids
            }
            val measuredFeatures = features.mapNotNull {
                measuredFeatureOrNull(it)
            }
            val referringFeatures = features.filter {
                it.kind == FeatureKind.REFERENCE && oppositeHandler.getOppositeFeature(it) == null
            }.map {
                measured(it, listOf(FeatureContent.NONE, FeatureContent.ONE, FeatureContent.SEVERAL), FeatureRelation.ReferredBy)
            }
            val classContents = addClassFeatureContents()
            val holderContents = addHolderContents(features)
            val contentsOfClasses = concreteClasses.associateWith { declaration ->
                ClassFeatureContents(
                    ownClass = classContents[declaration],
                    features = measuredFeatures.filter {
                        isOfClass(declaration, it.feature.eContainer())
                    },
                    referringFeatures = referringFeatures.filter {
                        isOfClass(declaration, it.feature.typeSpecification.domain)
                    },
                    holders = holderContents.filterKeys {
                        isOfClass(declaration, it)
                    }.values.maxByOrNull {
                        it.size
                    }.orEmpty(),
                )
            }
            for (declaration in classes) {
                val id = ids.getValue(declaration)
                elements[id] = elements.getValue(id).copy(
                    superclasses = declaration.superTypes.mapNotNull {
                        ids[it]
                    },
                    featureContents = contentsOfClasses[declaration]?.all.orEmpty(),
                )
            }
            return LibraryCatalogue(
                library = libraryOf(files, elements.values.toList()),
                ids = ids,
                blocks = blocks,
                classNames = classNames,
                contentsOfClasses = contentsOfClasses,
                referringFeatures = referringFeatures,
            )
        }

        private fun addDeclaration(
            root: OxstsModelPackage,
            element: NamedElement,
            file: String,
        ) {
            val kind = when (element) {
                is ClassDeclaration -> ElementKind.Class
                is FeatureDeclaration -> ElementKind.Feature
                is TransitionDeclaration -> ElementKind.Transition
                is PropertyDeclaration -> ElementKind.Property
                else -> return
            }
            val isAbstract = when (element) {
                is ClassDeclaration -> element.isAbstract
                is TransitionDeclaration -> element.isAbstract
                is PropertyDeclaration -> element.isAbstract
                else -> false
            }
            val name = NamingUtil.getName(element) ?: "unnamed"
            val owner = ids[element.eContainer()]
            val prefix = owner?.let {
                "$it."
            } ?: "${root.name}::"
            val notMeasured = if (isAbstract) {
                "abstract"
            } else {
                null
            }
            val id = add(element, "$prefix$name", kind, name, file, owner, notMeasured = notMeasured)
            if (element is TransitionDeclaration) {
                addOperations(element, id, file)
            }
        }

        private fun add(
            element: EObject,
            preferredId: String,
            kind: ElementKind,
            name: String,
            file: String,
            owner: String?,
            notMeasured: String? = null,
        ): String {
            val id = generateSequence(1) {
                it + 1
            }.map {
                if (it == 1) {
                    preferredId
                } else {
                    "$preferredId#$it"
                }
            }.first {
                it !in elements
            }
            val node = NodeModelUtils.findActualNodeFor(element)
            elements[id] = LibraryElement(id, kind, name, file, node.startLine, node.endLine, owner, notMeasured = notMeasured)
            ids[element] = id
            return id
        }

        private fun addBranch(
            operation: LibraryElement,
            name: String,
            decidedAt: CoverageTime,
        ): String {
            val id = branchId(operation.id, name)
            elements[id] = LibraryElement(id, ElementKind.Branch, name, operation.file, operation.firstLine, operation.lastLine, operation.id, decidedAt)
            return id
        }

        private fun addOperations(
            transition: TransitionDeclaration,
            transitionId: String,
            file: String,
        ) {
            val branches = mutableMapOf<SequenceOperation, String>()
            val operations = transition.eAllOfType<Operation>().filter {
                it !is SequenceOperation
            }.toList()
            for ((index, operation) in operations.withIndex()) {
                val owner = generateSequence(operation.eContainer()) {
                    it.eContainer()
                }.firstNotNullOf {
                    ids[it]
                }
                val id = add(operation, "$transitionId:${index + 1}", ElementKind.Operation, textOf(operation), file, owner, neverRunningReasonOrNull(operation))
                addBranches(operation, elements.getValue(id), branches)
            }
            for (sequence in transition.eAllOfType<SequenceOperation>()) {
                val directOperations = sequence.steps.mapNotNull {
                    ids[it]
                }
                blocks[sequence] = Block(transitionId, branches[sequence], directOperations)
            }
        }

        private fun addBranches(
            operation: Operation,
            element: LibraryElement,
            branches: MutableMap<SequenceOperation, String>,
        ) {
            when (operation) {
                is IfOperation -> {
                    branches[operation.body] = addBranch(element, BranchName.THEN, CoverageTime.VerificationTime)
                    val otherwise = addBranch(element, BranchName.ELSE, CoverageTime.VerificationTime)
                    if (operation.`else` != null) {
                        branches[operation.`else`] = otherwise
                    }
                }
                is ChoiceOperation -> {
                    for ((index, branch) in operation.branches.withIndex()) {
                        branches[branch] = addBranch(element, "branch ${index + 1}", CoverageTime.VerificationTime)
                    }
                }
                is ForOperation -> {
                    branches[operation.body] = addBranch(element, BranchName.AN_ELEMENT, CoverageTime.VerificationTime)
                }
                is InlineIfOperation -> {
                    addBranch(element, BranchName.THEN, CoverageTime.CompileTime)
                    addBranch(element, BranchName.ELSE, CoverageTime.CompileTime)
                }
                is InlineForOperation -> {
                    for (name in listOf(FeatureContent.NONE, FeatureContent.ONE, FeatureContent.SEVERAL)) {
                        addBranch(element, name, CoverageTime.CompileTime)
                    }
                    if (operation is InlineChoiceFor) {
                        addBranch(element, BranchName.FIRST_ELEMENT, CoverageTime.VerificationTime)
                        addBranch(element, BranchName.LATER_ELEMENT, CoverageTime.VerificationTime)
                    }
                }
            }
        }

        private fun neverRunningReasonOrNull(operation: Operation): String? {
            if (operation is AssumptionOperation && OxstsUtils.isConstantLiteralFalse(operation.expression)) {
                return "never holds, so no step runs it"
            }
            return null
        }

        private fun textOf(operation: Operation): String {
            val firstLine = NodeModelUtils.findActualNodeFor(operation).text.trim().lineSequence().first()
            return firstLine.removeSuffix("{").trim().take(MOST_NAME_LENGTH)
        }

        private fun concreteClassesOf(domain: ClassDeclaration): List<ClassDeclaration> {
            return concreteClasses.filter {
                inheritanceHandler.isSubDomainOf(it, domain)
            }
        }

        private fun measuredFeatureOrNull(feature: FeatureDeclaration): MeasuredFeature? {
            val names = contentNamesOf(feature, feature.typeSpecification.domain as ClassDeclaration)
            if (names.size < 2) {
                return null
            }
            return measured(feature, names, FeatureRelation.Holds)
        }

        private fun measured(
            feature: FeatureDeclaration,
            names: List<String>,
            relation: FeatureRelation,
        ): MeasuredFeature {
            val element = elements.getValue(ids.getValue(feature))
            return MeasuredFeature(
                feature,
                names.associateWith {
                    addContent(element, it, relation)
                },
            )
        }

        private fun addContent(
            of: LibraryElement,
            name: String,
            relation: FeatureRelation,
        ): String {
            val id = when (relation) {
                FeatureRelation.Holds -> branchId(of.id, name)
                FeatureRelation.ReferredBy -> "${of.id}/referred-by=$name"
                FeatureRelation.HeldBy -> "${of.id}/held-by=$name"
            }
            elements[id] = LibraryElement(id, ElementKind.FeatureContent, name, of.file, of.firstLine, of.lastLine, of.id, CoverageTime.CompileTime, relation = relation)
            return id
        }

        private fun isOfClass(declaration: ClassDeclaration, type: EObject?): Boolean {
            return type is ClassDeclaration && inheritanceHandler.isSubDomainOf(declaration, type)
        }

        private fun contentNamesOf(feature: FeatureDeclaration, type: ClassDeclaration): List<String> {
            val range = expressionTypeEvaluatorProvider.getEvaluator(feature).fromTypeSpecification(feature.typeSpecification).range
            val isOptional = range.lowerBound <= 0
            if (range.upperBound > 1) {
                return if (isOptional) {
                    listOf(FeatureContent.NONE, FeatureContent.ONE, FeatureContent.SEVERAL)
                } else {
                    listOf(FeatureContent.ONE, FeatureContent.SEVERAL)
                }
            }
            val fillers = concreteClassesOf(type)
            val filled = if (fillers.size in 2..MOST_CLASS_CONTENTS) {
                fillers.map {
                    classNames.getValue(it)
                }
            } else {
                listOf(
                    if (isOptional) {
                        FeatureContent.INSTANCE
                    } else {
                        FeatureContent.REDEFINED
                    },
                )
            }
            val hasDefault = feature.expression != null || feature.innerFeatures.isNotEmpty() ||
                (feature.kind == FeatureKind.CONTAINMENT && type.isAbstract)
            return when {
                isOptional -> listOf(FeatureContent.NOTHING) + filled
                hasDefault -> listOf(FeatureContent.NOT_REDEFINED) + filled
                else -> filled
            }
        }

        private fun addClassFeatureContents(): Map<ClassDeclaration, String> {
            val shared = classes.filter {
                concreteClassesOf(it).size > 1
            }
            val topmost = shared.filter { declaration ->
                shared.none {
                    it != declaration && inheritanceHandler.isSubDomainOf(declaration, it)
                }
            }
            return topmost.map {
                it to concreteClassesOf(it)
            }.filter { (_, concrete) ->
                concrete.size <= MOST_CLASS_CONTENTS
            }.flatMap { (declaration, concrete) ->
                val element = elements.getValue(ids.getValue(declaration))
                concrete.map {
                    it to addContent(element, classNames.getValue(it), FeatureRelation.Holds)
                }
            }.toMap()
        }

        private fun addHolderContents(features: List<FeatureDeclaration>): Map<ClassDeclaration, Map<FeatureDeclaration, String>> {
            val containments = features.filter {
                it.kind == FeatureKind.CONTAINMENT
            }
            val types = containments.map {
                it.typeSpecification.domain as ClassDeclaration
            }.distinct()
            return types.associateWith { type ->
                containments.filter {
                    isOfClass(type, it.typeSpecification.domain)
                }
            }.filterValues {
                it.size in 2..MOST_CLASS_CONTENTS
            }.mapValues { (type, holders) ->
                val element = elements.getValue(ids.getValue(type))
                holders.associateWith {
                    addContent(element, "${classNames[it.eContainer()] ?: NamingUtil.getName(it.eContainer())}.${it.name}", FeatureRelation.HeldBy)
                }
            }
        }
    }
}
