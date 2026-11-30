/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinersFinder;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class RedefinersFinderTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private RedefinersFinder redefinersFinder;

    @Test
    void aRedefineByNameAndARedefinesClauseBothRedefineTheInheritedFeature() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item {
            }
            class Base {
                contains part: Item
            }
            class Child : Base {
                redefine contains part: Item
                contains other: Item redefines part
            }
            class Inner {
                refers target: Item[0..1]
            }
            class Outer {
                contains first: Item
                contains inner: Inner {
                    redefine refers target: Item[0..1] = first
                    refers alternative: Item[0..1] redefines target
                }
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var part = parsedPackage.classByName("Base").featureByName("part").eObject();
        var target = parsedPackage.classByName("Inner").featureByName("target").eObject();

        assertThat(redefinersFinder.getRedefinerDeclarations(part))
                .extracting(NamingUtil::getName)
                .containsExactlyInAnyOrder("part", "other");
        assertThat(redefinersFinder.getRedefinerDeclarations(target))
                .extracting(NamingUtil::getName)
                .containsExactlyInAnyOrder("target", "alternative");
    }
}
