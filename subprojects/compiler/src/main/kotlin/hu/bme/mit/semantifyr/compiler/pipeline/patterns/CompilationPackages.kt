/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.scoping.imports.ImportCollector
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.naming.IQualifiedNameProvider
import org.eclipse.xtext.naming.QualifiedName

// a package is every file of the resource set declaring it; an unnamed package is its one file
class CompilationPackages @Inject constructor(
    private val importCollector: ImportCollector,
    private val qualifiedNameProvider: IQualifiedNameProvider,
) {

    fun casePackageFiles(caseClass: ClassDeclaration): List<OxstsModelPackage> {
        val casePackage = EcoreUtil2.getContainerOfType(caseClass, OxstsModelPackage::class.java)
        val packageName = qualifiedNameProvider.getFullyQualifiedName(casePackage) ?: return listOf(casePackage)
        return namedPackageFiles(casePackage)[packageName].orEmpty()
    }

    // the case's package, every package it reaches through imports, the implicit one included, and every package declaring a class an instance has
    fun visiblePackageFiles(
        caseClass: ClassDeclaration,
        instanceClasses: Collection<ClassDeclaration>,
    ): List<OxstsModelPackage> {
        val packageFiles = namedPackageFiles(EcoreUtil2.getContainerOfType(caseClass, OxstsModelPackage::class.java))
        val visited = LinkedHashSet<OxstsModelPackage>()
        val queue = ArrayDeque(casePackageFiles(caseClass))
        while (queue.any()) {
            val file = queue.removeFirst()
            if (!visited.add(file)) {
                continue
            }
            for (import in importCollector.getDirectImports(file.eResource())) {
                queue += packageFiles[import.packageName].orEmpty()
            }
        }
        for (instanceClass in instanceClasses) {
            val declaringFile = EcoreUtil2.getContainerOfType(instanceClass, OxstsModelPackage::class.java)
            val packageName = qualifiedNameProvider.getFullyQualifiedName(declaringFile)
            if (packageName == null) {
                visited += declaringFile
            } else {
                visited += packageFiles[packageName].orEmpty()
            }
        }
        return visited.toList()
    }

    private fun namedPackageFiles(context: OxstsModelPackage): Map<QualifiedName, List<OxstsModelPackage>> {
        val files = LinkedHashMap<QualifiedName, MutableList<OxstsModelPackage>>()
        for (resource in context.eResource().resourceSet.resources.toList()) {
            val modelPackage = resource.contents.firstOrNull() as? OxstsModelPackage ?: continue
            val packageName = qualifiedNameProvider.getFullyQualifiedName(modelPackage) ?: continue
            files.getOrPut(packageName) {
                mutableListOf()
            } += modelPackage
        }
        return files
    }

}
