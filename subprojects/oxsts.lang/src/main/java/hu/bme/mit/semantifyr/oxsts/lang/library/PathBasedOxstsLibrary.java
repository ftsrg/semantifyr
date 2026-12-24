/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.library;

import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.FileExtensionProvider;

public abstract class PathBasedOxstsLibrary implements OxstsLibrary {

    protected final FileExtensionProvider fileExtensionProvider;

    protected final ResourceUriProvider resourceUriProvider;

    protected PathBasedOxstsLibrary(
            FileExtensionProvider fileExtensionProvider, ResourceUriProvider resourceUriProvider) {
        this.fileExtensionProvider = fileExtensionProvider;
        this.resourceUriProvider = resourceUriProvider;
    }

    protected abstract Path getLibraryPath();

    protected URI resolveUri(QualifiedName name, String suffix) {
        var path = LibraryResolutionUtil.qualifiedNameToPath(name, suffix);
        var absolutePath = getLibraryPath().resolve(path);
        return resourceUriProvider.createFileUri(absolutePath);
    }

    protected Iterable<URI> getIncludedResourceUris() {
        try (var fileStream = Files.walk(getLibraryPath(), FileVisitOption.FOLLOW_LINKS)) {
            return fileStream
                    .map(Path::toFile)
                    .filter(file -> LibraryResolutionUtil.hasLanguageExtension(fileExtensionProvider, file.getName()))
                    .map(file -> resourceUriProvider.createFileUri(file.toPath()))
                    .toList();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void loadLibrary(ResourceSet resourceSet) {
        for (var uri : getIncludedResourceUris()) {
            resourceSet.getResource(uri, true);
        }
    }
}
