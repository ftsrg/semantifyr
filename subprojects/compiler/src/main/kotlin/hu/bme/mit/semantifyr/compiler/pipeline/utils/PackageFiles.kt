/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.utils

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import org.eclipse.xtext.naming.IQualifiedNameProvider
import org.eclipse.xtext.naming.QualifiedName
import org.eclipse.xtext.util.Tuples

// a file without a package is a package of its own
class PackageFiles @Inject constructor(
    private val cache: OnResourceSetChangeEvictingCache,
    private val qualifiedNameProvider: IQualifiedNameProvider,
) {

    fun filesOf(file: OxstsModelPackage): List<OxstsModelPackage> {
        val name = qualifiedNameProvider.getFullyQualifiedName(file) ?: return listOf(file)
        return filesNamed(name, file)
    }

    fun filesNamed(
        name: QualifiedName,
        context: OxstsModelPackage,
    ): List<OxstsModelPackage> {
        return filesByName(context)[name].orEmpty()
    }

    private fun filesByName(context: OxstsModelPackage): Map<QualifiedName, List<OxstsModelPackage>> {
        val resourceSet = context.eResource().resourceSet
        return cache.get(Tuples.create(CACHE_KEY, resourceSet), context.eResource()) {
            val files = LinkedHashMap<QualifiedName, MutableList<OxstsModelPackage>>()
            for (resource in resourceSet.resources.toList()) {
                val modelPackage = resource.contents.firstOrNull() as? OxstsModelPackage ?: continue
                val name = qualifiedNameProvider.getFullyQualifiedName(modelPackage) ?: continue
                files.getOrPut(name) {
                    mutableListOf()
                } += modelPackage
            }
            files
        }
    }

    companion object {
        private const val CACHE_KEY = "hu.bme.mit.semantifyr.compiler.pipeline.utils.PackageFiles.CACHE_KEY"
    }

}
