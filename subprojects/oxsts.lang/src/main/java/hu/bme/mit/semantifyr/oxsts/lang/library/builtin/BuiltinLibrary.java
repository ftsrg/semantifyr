/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.library.builtin;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary;
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.FileExtensionProvider;

@Singleton
public class BuiltinLibrary extends ClasspathBasedOxstsLibrary {

    public static final QualifiedName BUILTIN_LIBRARY_NAME = QualifiedName.create("semantifyr");

    private static final QualifiedName BUILTIN_FILE_NAME = QualifiedName.create("standard");

    private static final String RESOURCE_PREFIX = "hu/bme/mit/semantifyr/oxsts/lang/library";

    private final Supplier<URI> builtinResourceUri;

    @Inject
    public BuiltinLibrary(FileExtensionProvider fileExtensionProvider, ResourceUriProvider resourceUriProvider) {
        super(
                fileExtensionProvider,
                resourceUriProvider,
                BuiltinLibrary.class.getClassLoader(),
                RESOURCE_PREFIX,
                Path.of(System.getProperty("user.home")).resolve(".semantifyr").resolve("builtin"));
        builtinResourceUri = Suppliers.memoize(
                () -> resolveUri(BUILTIN_FILE_NAME, "." + fileExtensionProvider.getPrimaryFileExtension()));
    }

    public URI getBuiltinResourceUri() {
        return builtinResourceUri.get();
    }

    @Override
    public Iterable<URI> getImplicitImports() {
        return List.of(getBuiltinResourceUri());
    }
}
