/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.library;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider;
import hu.bme.mit.semantifyr.utils.files.ClasspathBundle;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.xtext.resource.FileExtensionProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClasspathBasedOxstsLibrary extends PathBasedOxstsLibrary {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClasspathBasedOxstsLibrary.class);

    private final Supplier<Path> extractedLibraryPath;

    public ClasspathBasedOxstsLibrary(
            FileExtensionProvider fileExtensionProvider,
            ResourceUriProvider resourceUriProvider,
            ClassLoader classLoader,
            String resourcePrefix,
            Path baseDirectory) {
        super(fileExtensionProvider, resourceUriProvider);
        var bundle = new ClasspathBundle(
                classLoader,
                stripSlashes(resourcePrefix),
                name -> LibraryResolutionUtil.hasLanguageExtension(fileExtensionProvider, name));
        extractedLibraryPath = Suppliers.memoize(() -> {
            var path = bundle.extractTo(baseDirectory);
            LOGGER.debug(
                    "Classpath library of the Semantifyr Language under '{}' resolved to '{}'", baseDirectory, path);
            return path;
        });
    }

    public Path getExtractedLibraryPath() {
        return extractedLibraryPath.get();
    }

    @Override
    protected Path getLibraryPath() {
        return getExtractedLibraryPath();
    }

    @Override
    public Iterable<URI> getImplicitImports() {
        return List.of();
    }

    private static String stripSlashes(String prefix) {
        return prefix.replaceAll("^/+", "").replaceAll("/+$", "");
    }
}
