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
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.lang.scoping.imports.PackageFileCollector
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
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
) {

    fun evaluablePatterns(instanceTree: InstanceTree): Set<PatternDefinition> {
        val roots = LinkedHashSet(caseFilesOf(instanceTree))
        roots += classFilesOf(instanceClassesOf(instanceTree))
        return closureOf(checkedPatterns(instanceTree) + referencedPatterns(roots))
    }

    fun checkedPatterns(instanceTree: InstanceTree): List<PatternDefinition> {
        val instanceClasses = instanceClassesOf(instanceTree)
        val files = LinkedHashSet(packageFileCollector.withImports(caseFilesOf(instanceTree)))
        files += classFilesOf(instanceClasses)
        return files.flatMap {
            EcoreUtil2.eAllOfType(it, PatternDefinition::class.java)
        }.filter {
            isChecked(it, instanceClasses)
        }
    }

    fun holdersOf(
        definition: PatternDefinition,
        universe: Instance,
    ): Collection<Instance> {
        val owner = definition.eContainer() as? DomainDeclaration ?: return listOf(universe)
        return instanceCollector.instancesOfType(universe, owner)
    }

    private fun caseFilesOf(instanceTree: InstanceTree): List<OxstsModelPackage> {
        return packageFilesOf((instanceTree.rootInstance.domain as InlinedOxsts).classDeclaration)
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
            is PatternDeclaration -> definition.isError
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
