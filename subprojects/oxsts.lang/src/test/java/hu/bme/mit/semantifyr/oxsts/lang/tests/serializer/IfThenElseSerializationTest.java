/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.serializer;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.serializer.ISerializer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class IfThenElseSerializationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ISerializer serializer;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "(if guard then 1 else 2) == 3",
                "(if guard then 1 else 2) + 3 == 4",
                "(if guard then 1 else 2) < 3",
                "(if guard then 1 else 2)..3 == 4",
                "(if guard then guard else guard) && guard",
                "guard && (if guard then guard else guard)",
                "if guard then (if guard then 1 else 2) == 3 else 4 == 5",
                "(4 + if guard then 1 else 2) == 7",
                "(4 + if guard then 1 else 2) + 5",
            })
    void serializedCopyRoundTrips(String expression) {
        var original = parseHelper.parse(template(expression));
        original.assertNoResourceErrors();
        var originalPackage = original.getOxstsPackage();
        var copy = EcoreUtil.copy(originalPackage);
        originalPackage.eResource().getContents().set(0, copy);

        var reparsed = parseHelper.parse(serializer.serialize(copy));
        reparsed.assertNoResourceErrors();

        assertThat(EcoreUtil.equals(originalPackage, reparsed.getOxstsPackage()))
                .isTrue();
    }

    private String template(String expression) {
        return """
            package test
            class Host {
                var guard: bool := true
                var result: bool := true
                redefine tran {
                    result := %s
                }
            }
            """.formatted(expression);
    }
}
