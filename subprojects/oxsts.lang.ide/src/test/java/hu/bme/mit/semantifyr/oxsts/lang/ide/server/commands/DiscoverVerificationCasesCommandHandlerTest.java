/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import hu.bme.mit.semantifyr.oxsts.lang.ide.OxstsLanguageServerTest;
import java.util.List;
import org.eclipse.lsp4j.ExecuteCommandCapabilities;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.junit.jupiter.api.Test;

class DiscoverVerificationCasesCommandHandlerTest extends OxstsLanguageServerTest {

    @Test
    void aModelInTheArtifactsDirectoryHasNoCases() throws Exception {
        var modelUri = writeFile("lamp.semantifyr", lampModel("example::lamp"));
        var artifactUri = writeFile(".artifacts/lamp.Reachable/witness.semantifyr", lampModel("example::witness"));
        initialize(params -> {
            params.setInitializationOptions(JsonParser.parseString("""
                    {"semantifyr": {"artifacts": {"location": "workspace"}}}
                    """));
            params.setRootUri(root.toURI().toString());
            params.getCapabilities().getWorkspace().setExecuteCommand(new ExecuteCommandCapabilities());
        });
        open(modelUri, lampModel("example::lamp"));
        open(artifactUri, lampModel("example::witness"));

        assertThat(discover(modelUri)).hasSize(1);
        assertThat(discover(artifactUri)).isEmpty();
    }

    private List<?> discover(String uri) throws Exception {
        return (List<?>) languageServer
                .executeCommand(new ExecuteCommandParams("oxsts.case.discover", List.of(new JsonPrimitive(uri))))
                .get();
    }

    private static String lampModel(String packageName) {
        return """
                package %s

                @VerificationCase
                class Reachable {
                    var on: bool := false

                    redefine tran {
                        on := true
                    }

                    redefine prop {
                        return EF on
                    }
                }
                """.formatted(packageName);
    }
}
