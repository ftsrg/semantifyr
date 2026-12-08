/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class InheritanceHandlerTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private InheritanceHandler inheritanceHandler;

    @Test
    void aClassIsASubDomainOfItselfAndOfEveryClassItInheritsFrom() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Device { }
            class Lamp : Device { }
            class Spotlight : Lamp { }
            class Switch { }
            """);
        parsedPackage.assertNoResourceErrors();
        var device = parsedPackage.classByName("Device").eObject();
        var lamp = parsedPackage.classByName("Lamp").eObject();
        var spotlight = parsedPackage.classByName("Spotlight").eObject();
        var lightSwitch = parsedPackage.classByName("Switch").eObject();

        assertThat(inheritanceHandler.isSubDomainOf(lamp, lamp)).isTrue();
        assertThat(inheritanceHandler.isSubDomainOf(spotlight, device)).isTrue();
        assertThat(inheritanceHandler.isSubDomainOf(device, lamp)).isFalse();
        assertThat(inheritanceHandler.isSubDomainOf(lightSwitch, device)).isFalse();
    }
}
