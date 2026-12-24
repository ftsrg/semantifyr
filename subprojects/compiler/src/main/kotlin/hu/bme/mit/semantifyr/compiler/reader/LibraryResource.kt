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
        if (libraryFolderOrNull(resource) == null) {
            resource.eAdapters() += LibraryMark(folder)
        }
    }

    fun libraryFolderOrNull(resource: Resource): Path? {
        return resource.eAdapters().firstNotNullOfOrNull {
            it as? LibraryMark
        }?.folder
    }

}
