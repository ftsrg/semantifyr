/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.eclipse.xtext.util.CancelIndicator;
import org.junit.jupiter.api.Test;

class SemantifyrCommandServiceTest {

    private final CommandHandler verify = handlerOf("test.verify");

    private final CommandHandler inline = handlerOf("test.inline");

    private final SemantifyrCommandService service = new SemantifyrCommandService() {
        @Override
        protected List<CommandHandler> getCommandHandlers() {
            return List.of(verify, inline);
        }
    };

    @Test
    void everyHandlersIdIsRegistered() {
        assertThat(service.initialize()).containsExactly("test.verify", "test.inline");
    }

    @Test
    void aCommandIsExecutedByTheHandlerOfItsIdAlone() {
        var access = mock(ILanguageServerAccess.class);
        var params = new ExecuteCommandParams("test.inline", List.of());
        when(inline.execute(params, access, CancelIndicator.NullImpl)).thenReturn("inlined");

        var result = service.execute(params, access, CancelIndicator.NullImpl);

        assertThat(result).isEqualTo("inlined");
        verify(verify, never()).execute(params, access, CancelIndicator.NullImpl);
    }

    @Test
    void aCommandNoHandlerKnowsGivesNoResult() {
        var params = new ExecuteCommandParams("test.unknown", List.of());

        var result = service.execute(params, mock(ILanguageServerAccess.class), CancelIndicator.NullImpl);

        assertThat(result).isNull();
    }

    private static CommandHandler handlerOf(String id) {
        var handler = mock(CommandHandler.class);
        when(handler.getId()).thenReturn(id);
        return handler;
    }
}
