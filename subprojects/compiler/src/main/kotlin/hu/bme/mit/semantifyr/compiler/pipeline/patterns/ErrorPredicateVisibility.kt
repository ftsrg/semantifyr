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
        val casePackage = EcoreUtil2.getContainerOfType(caseClass, OxstsModelPackage::class.java)
        val visible = LinkedHashSet<OxstsModelPackage>()
        val queue = ArrayDeque(packageFiles.filesOf(casePackage))
        while (queue.any()) {
            val file = queue.removeFirst()
            if (!visible.add(file)) {
                continue
            }
            for (import in importCollector.getDirectImports(file.eResource())) {
                queue += packageFiles.filesNamed(import.packageName, file)
            }
        }
        for (instanceClass in instanceClasses) {
            visible += packageFiles.filesOf(EcoreUtil2.getContainerOfType(instanceClass, OxstsModelPackage::class.java))
        }
        return visible.toList()
    }

}
