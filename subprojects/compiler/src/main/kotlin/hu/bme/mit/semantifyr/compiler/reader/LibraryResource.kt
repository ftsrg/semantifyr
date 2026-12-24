/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.reader

import org.eclipse.emf.common.notify.impl.AdapterImpl
import org.eclipse.emf.ecore.resource.Resource

object LibraryResource {

    private class LibraryMark : AdapterImpl()

    fun mark(resource: Resource) {
        if (!isMarked(resource)) {
            resource.eAdapters() += LibraryMark()
        }
    }

    fun isMarked(resource: Resource): Boolean {
        return resource.eAdapters().any {
            it is LibraryMark
        }
    }

}
