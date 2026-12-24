/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.hierarchy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.JsonParser;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.junit.jupiter.api.Test;

class HierarchyItemDataTest {

    @Test
    void dataThatIsAlreadyTheRecordIsTakenAsIs() {
        var data = new HierarchyItemData("file:///model.semantifyr", "file:///model.semantifyr#/0");

        assertThat(HierarchyItemData.of(data)).isSameAs(data);
    }

    @Test
    void dataTheClientSendsBackIsReadFromItsJson() {
        var json = JsonParser.parseString("""
                {"documentUri": "file:///model.semantifyr", "elementUri": "file:///model.semantifyr#/0"}
                """);

        assertThat(HierarchyItemData.of(json))
                .isEqualTo(new HierarchyItemData("file:///model.semantifyr", "file:///model.semantifyr#/0"));
    }

    @Test
    void anItemWithoutDataIsRefused() {
        assertThatThrownBy(() -> HierarchyItemData.of(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HierarchyItemData.of("not data")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theElementIsResolvedInTheResourceSetOfTheDocument() {
        var resourceSet = new ResourceSetImpl();
        var document = new XMIResourceImpl(URI.createURI("test:/document.xmi"));
        var other = new XMIResourceImpl(URI.createURI("test:/other.xmi"));
        resourceSet.getResources().add(document);
        resourceSet.getResources().add(other);
        var element = EcoreFactory.eINSTANCE.createEClass();
        other.getContents().add(element);
        var elementUri = other.getURI().appendFragment(other.getURIFragment(element));

        var data = new HierarchyItemData(document.getURI().toString(), elementUri.toString());

        assertThat(data.resolve(document)).isSameAs(element);
    }
}
