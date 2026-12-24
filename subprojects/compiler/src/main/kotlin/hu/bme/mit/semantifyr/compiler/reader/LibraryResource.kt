/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.reader

import org.eclipse.emf.common.notify.impl.AdapterImpl
import org.eclipse.emf.ecore.resource.Resource
import java.nio.file.Path

object LibraryResource {

    private class LibraryMark(
        val folder: Path,
    ) : AdapterImpl()

    fun mark(resource: Resource, folder: Path) {
        if (folderOrNull(resource) == null) {
            resource.eAdapters() += LibraryMark(folder)
        }
    }

    // the folder of the library a resource belongs to, and null for one of the model
    fun folderOrNull(resource: Resource): Path? {
        return resource.eAdapters().firstNotNullOfOrNull {
            it as? LibraryMark
        }?.folder
    }

}
