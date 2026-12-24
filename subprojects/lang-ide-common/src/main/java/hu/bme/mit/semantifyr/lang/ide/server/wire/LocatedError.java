/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.wire;

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider;
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation;

public record LocatedError(String description, String location, String qualifiedName) {

    public static LocatedError of(LocatedDiagnostic diagnostic, OxstsQualifiedNameProvider qualifiedNameProvider) {
        var declaration = diagnostic.getLocation();
        return new LocatedError(
                diagnostic.getDescription(),
                SourceLocation.positionOf(declaration),
                qualifiedNameProvider.getFullyQualifiedNameStringOrNull(declaration));
    }
}
