/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration

class ObservedPropertiesProvider @Inject constructor(
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
    private val builtinAnnotationHandler: BuiltinAnnotationHandler,
) {
    fun getObservedProperties(domain: DomainDeclaration): List<PropertyDeclaration> {
        return domainMemberCollectionProvider.getMemberCollection(domain).declarations.filterIsInstance<PropertyDeclaration>().filter {
            it.name != null && it.parameters.isEmpty() && builtinAnnotationHandler.isPropertyTraced(it)
        }
    }
}
