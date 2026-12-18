/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.library;

import com.google.inject.Inject;
import org.eclipse.emf.common.notify.impl.AdapterImpl;

public class LibraryAdapter extends AdapterImpl {

    private final OxstsLibrary library;

    @Inject
    public LibraryAdapter(OxstsLibraryProvider libraryProvider) {
        library = libraryProvider.getLibrary();
    }

    @Override
    public boolean isAdapterForType(Object type) {
        return type == LibraryAdapter.class;
    }

    public OxstsLibrary getLibrary() {
        return library;
    }
}
