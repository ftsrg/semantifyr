/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import com.google.inject.Provider;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.imports.PackageFileCollector;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import java.util.List;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.resource.XtextResourceSet;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PackageFileCollectorTest {

    @Inject
    private ParseHelper<OxstsModelPackage> parseHelper;

    @Inject
    private Provider<XtextResourceSet> resourceSetProvider;

    @Inject
    private PackageFileCollector packageFileCollector;

    @Test
    void importsAreFollowedTransitivelyToEveryFileOfAnImportedPackage() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var house = parseHelper.parse("""
            package example::house
            import example::rooms
            """, resourceSet);
        var kitchen = parseHelper.parse("""
            package example::rooms
            import example::lamps
            """, resourceSet);
        var bedroom = parseHelper.parse("""
            package example::rooms
            """, resourceSet);
        var lamps = parseHelper.parse("""
            package example::lamps
            """, resourceSet);
        var garden = parseHelper.parse("""
            package example::garden
            """, resourceSet);
        EcoreUtil.resolveAll(resourceSet);

        var reached = packageFileCollector.withImports(List.of(house));

        assertThat(reached).contains(house, kitchen, bedroom, lamps).doesNotContain(garden);
    }

    @Test
    void packagesImportingEachOtherReachEachOther() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var house = parseHelper.parse("""
            package example::house
            import example::rooms
            """, resourceSet);
        var rooms = parseHelper.parse("""
            package example::rooms
            import example::house
            """, resourceSet);
        EcoreUtil.resolveAll(resourceSet);

        var reached = packageFileCollector.withImports(List.of(house));

        assertThat(reached).contains(house, rooms);
    }

    @Test
    void theFilesOfAPackageAreEveryFileDeclaringIt() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var kitchen = parseHelper.parse("""
            package example::rooms
            """, resourceSet);
        var bedroom = parseHelper.parse("""
            package example::rooms
            """, resourceSet);
        parseHelper.parse("""
            package example::lamps
            """, resourceSet);
        EcoreUtil.resolveAll(resourceSet);

        assertThat(packageFileCollector.packageFilesOf(kitchen)).containsExactlyInAnyOrder(kitchen, bedroom);
    }

    @Test
    void aFileWithoutAPackageStatementIsItsOwnPackage() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var lesson = parseHelper.parse("""
            class Lamp
            """, resourceSet);
        parseHelper.parse("""
            class Switch
            """, resourceSet);
        EcoreUtil.resolveAll(resourceSet);

        assertThat(packageFileCollector.packageFilesOf(lesson)).containsExactly(lesson);
    }
}
