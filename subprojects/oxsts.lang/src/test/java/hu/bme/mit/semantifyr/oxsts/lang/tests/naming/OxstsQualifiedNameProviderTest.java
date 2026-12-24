/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.naming;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class OxstsQualifiedNameProviderTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private OxstsQualifiedNameProvider qualifiedNameProvider;

    @Test
    void onlyANamedElementHasAQualifiedNameString() {
        var parsedPackage = parseHelper.parse("""
            package example::lights
            class Lamp {
                refers brightness: int = 3
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var brightness = parsedPackage.classByName("Lamp").featureByName("brightness");

        assertThat(qualifiedNameProvider.getFullyQualifiedNameStringOrNull(brightness.eObject()))
                .isEqualTo("example::lights::Lamp::brightness");
        assertThat(qualifiedNameProvider.getFullyQualifiedNameStringOrNull(brightness.expression()))
                .isNull();
    }
}
