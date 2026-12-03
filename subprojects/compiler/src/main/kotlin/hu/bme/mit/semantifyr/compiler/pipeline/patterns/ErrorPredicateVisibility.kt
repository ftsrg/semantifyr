/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.PackageFiles
import hu.bme.mit.semantifyr.oxsts.lang.scoping.imports.ImportCollector
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import org.eclipse.xtext.EcoreUtil2

class ErrorPredicateVisibility @Inject constructor(
    private val packageFiles: PackageFiles,
    private val importCollector: ImportCollector,
) {

    fun visiblePackageFiles(
        caseClass: ClassDeclaration,
        instanceClasses: Collection<ClassDeclaration>,
    ): List<OxstsModelPackage> {
        val visible = LinkedHashSet(withImports(packageFiles.filesOf(packageOf(caseClass))))
        for (instanceClass in instanceClasses) {
            visible += packageFiles.filesOf(packageOf(instanceClass))
        }
        return visible.toList()
    }

    // a pattern is called from a file of the case's package or of an instance's class, or from one they import
    fun callablePackageFiles(
        caseClass: ClassDeclaration,
        instanceClasses: Collection<ClassDeclaration>,
    ): List<OxstsModelPackage> {
        val roots = packageFiles.filesOf(packageOf(caseClass)) + instanceClasses.flatMap {
            packageFiles.filesOf(packageOf(it))
        }
        return withImports(roots).toList()
    }

    private fun withImports(roots: Collection<OxstsModelPackage>): Set<OxstsModelPackage> {
        val reached = LinkedHashSet<OxstsModelPackage>()
        val queue = ArrayDeque(roots)
        while (queue.any()) {
            val file = queue.removeFirst()
            if (!reached.add(file)) {
                continue
            }
            for (import in importCollector.getDirectImports(file.eResource())) {
                queue += packageFiles.filesNamed(import.packageName, file)
            }
        }
        return reached
    }

    private fun packageOf(classDeclaration: ClassDeclaration): OxstsModelPackage {
        return EcoreUtil2.getContainerOfType(classDeclaration, OxstsModelPackage::class.java)
    }

}
