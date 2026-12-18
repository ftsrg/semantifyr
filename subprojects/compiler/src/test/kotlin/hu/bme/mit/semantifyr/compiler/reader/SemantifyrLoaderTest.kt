/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.reader

import com.google.inject.Inject
import com.google.inject.Provider
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.xtext.resource.DerivedStateAwareResource
import org.eclipse.xtext.resource.XtextResourceSet
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

@InjectWithOxsts
class SemantifyrLoaderTest {
    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    @Inject
    private lateinit var semantifyrLoader: SemantifyrLoader

    @Test
    fun `copying a resource set installs no derived state in it`() {
        val resourceSet = resourceSetProvider.get()
        val resource = resourceSet.createResource(URI.createURI("model.semantifyr")) as DerivedStateAwareResource
        resource.load(ByteArrayInputStream("package model".toByteArray()), emptyMap<Any, Any>())

        semantifyrLoader.fromResourceSet(resourceSet, emptyMap())

        assertThat(resource.isFullyInitialized).isFalse()
    }
}
