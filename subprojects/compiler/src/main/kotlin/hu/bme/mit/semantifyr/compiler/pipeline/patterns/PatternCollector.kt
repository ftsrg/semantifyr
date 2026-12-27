/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceCollector
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.caseClass
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.lang.scoping.imports.PackageFileCollector
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2

class PatternCollector @Inject constructor(
    private val packageFileCollector: PackageFileCollector,
    private val inheritanceHandler: InheritanceHandler,
    private val instanceCollector: InstanceCollector,
    private val patternTypeResolver: PatternTypeResolver,
) {

    fun evaluablePatterns(instanceTree: InstanceTree): Set<PatternDefinition> {
        val instanceClasses = instanceClassesOf(instanceTree)
        val caseFiles = caseFilesOf(instanceTree)
        val roots = LinkedHashSet(caseFiles)
        roots += classFilesOf(instanceClasses)
        return closureOf(checkedPatterns(caseFiles, instanceClasses) + referencedPatterns(roots))
    }

    fun checkedPatterns(instanceTree: InstanceTree): List<PatternDefinition> {
        return checkedPatterns(caseFilesOf(instanceTree), instanceClassesOf(instanceTree))
    }

    fun holdersOf(
        definition: PatternDefinition,
        universe: Instance,
    ): Collection<Instance> {
        val holder = patternTypeResolver.holderTypeOrNull(definition) ?: return listOf(universe)
        return instanceCollector.instancesOfType(universe, holder.domain)
    }

    private fun checkedPatterns(
        caseFiles: List<OxstsModelPackage>,
        instanceClasses: Set<ClassDeclaration>,
    ): List<PatternDefinition> {
        val files = LinkedHashSet(packageFileCollector.withImports(caseFiles))
        files += classFilesOf(instanceClasses)
        return files.flatMap {
            EcoreUtil2.eAllOfType(it, PatternDefinition::class.java)
        }.filter {
            isChecked(it, instanceClasses)
        }
    }

    private fun caseFilesOf(instanceTree: InstanceTree): List<OxstsModelPackage> {
        return packageFilesOf(instanceTree.caseClass)
    }

    private fun classFilesOf(instanceClasses: Set<ClassDeclaration>): List<OxstsModelPackage> {
        return instanceClasses.flatMap {
            packageFilesOf(it)
        }
    }

    private fun isChecked(
        definition: PatternDefinition,
        instanceClasses: Set<ClassDeclaration>,
    ): Boolean {
        val owner = definition.eContainer()
        if (owner is ClassDeclaration && owner !in instanceClasses) {
            return false
        }
        return when (definition) {
            is PatternDeclaration -> OxstsUtils.isReported(definition)
            is FeatureDeclaration -> OxstsUtils.isDerivedByPattern(definition)
            else -> false
        }
    }

    private fun referencedPatterns(roots: Set<OxstsModelPackage>): List<PatternDefinition> {
        val patterns = mutableListOf<PatternDefinition>()
        val visited = mutableSetOf<EObject>()
        val queue = ArrayDeque<EObject>(roots)
        while (queue.isNotEmpty()) {
            for (referenced in referencesOutsidePatterns(queue.removeFirst())) {
                if (referenced.eIsProxy() || referenced is OxstsModelPackage || !visited.add(referenced)) {
                    continue
                }
                if (referenced is PatternDefinition && OxstsUtils.isDefinedByPattern(referenced)) {
                    patterns += referenced
                } else if (EcoreUtil2.getContainerOfType(referenced, OxstsModelPackage::class.java) !in roots) {
                    queue += referenced
                }
            }
        }
        return patterns
    }

    private fun referencesOutsidePatterns(element: EObject): List<EObject> {
        val references = element.eCrossReferences().toMutableList()
        val contents = element.eAllContents()
        while (contents.hasNext()) {
            val content = contents.next()
            if (content is PatternDefinition && OxstsUtils.isDefinedByPattern(content)) {
                contents.prune()
            } else {
                references += content.eCrossReferences()
            }
        }
        return references
    }

    private fun closureOf(patterns: Collection<PatternDefinition>): Set<PatternDefinition> {
        val closure = mutableSetOf<PatternDefinition>()
        val queue = ArrayDeque(patterns)
        while (queue.isNotEmpty()) {
            val pattern = queue.removeFirst()
            if (!closure.add(pattern)) {
                continue
            }
            for (atom in EcoreUtil2.eAllOfType(pattern, PatternAtom::class.java)) {
                val called = atom.symbol
                if (called is PatternDefinition && !called.eIsProxy() && OxstsUtils.isDefinedByPattern(called)) {
                    queue += called
                }
            }
        }
        return closure
    }

    private fun instanceClassesOf(instanceTree: InstanceTree): Set<ClassDeclaration> {
        return instanceTree.rootInstance.treeSequence().flatMap {
            inheritanceHandler.getTransitiveSuperDomains(it.domain)
        }.filterIsInstance<ClassDeclaration>().toSet()
    }

    private fun packageFilesOf(classDeclaration: ClassDeclaration): List<OxstsModelPackage> {
        return packageFileCollector.packageFilesOf(EcoreUtil2.getContainerOfType(classDeclaration, OxstsModelPackage::class.java))
    }

}
