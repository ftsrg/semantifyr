/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.transformation.xsts

import hu.bme.mit.semantifyr.backend.scopes.VerificationScoped
import hu.bme.mit.semantifyr.xsts.lang.XstsStandaloneSetup
import hu.bme.mit.semantifyr.xsts.lang.xsts.XstsModel
import org.eclipse.emf.common.util.URI
import org.eclipse.xtext.resource.IResourceServiceProvider
import org.eclipse.xtext.resource.XtextResourceSet

// one injector per JVM, which builds the serializer's grammar analyses when it is created
private val xstsSetup = XstsStandaloneSetup()
private val xstsInjector by lazy {
    xstsSetup.createInjectorAndDoEMFRegistration()
}

@VerificationScoped
class XstsModelCreator {

    fun createEmptyXsts(xstsUri: URI): XstsModel {
        registerAfterReset()
        val resourceSet = xstsInjector.getInstance(XtextResourceSet::class.java)
        val resource = resourceSet.createResource(xstsUri)

        val xstsModel = XstsFactory.createXstsModel()
        resource.contents += xstsModel

        return xstsModel
    }

    fun save(xstsModel: XstsModel) {
        registerAfterReset()
        xstsModel.eResource().save(emptyMap<Any, Any>())
    }

    // test injectors restore the global EMF registries after every test, dropping the registration
    private fun registerAfterReset() {
        if ("xsts" in IResourceServiceProvider.Registry.INSTANCE.extensionToFactoryMap) {
            return
        }
        synchronized(xstsInjector) {
            if ("xsts" !in IResourceServiceProvider.Registry.INSTANCE.extensionToFactoryMap) {
                xstsSetup.register(xstsInjector)
            }
        }
    }
}
