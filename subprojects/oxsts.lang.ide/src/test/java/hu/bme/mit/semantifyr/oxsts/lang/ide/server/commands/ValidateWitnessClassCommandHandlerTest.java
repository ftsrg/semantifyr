/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.WitnessValidationResult;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.util.List;
import java.util.function.Supplier;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ValidateWitnessClassCommandHandlerTest {

    private static final String PORTFOLIO_ID = "theta";

    @Mock
    private ServerSettings serverSettings;

    @Mock
    private SemantifyrVerifierFactory semantifyrVerifierFactory;

    @Mock
    private ILanguageServerAccess access;

    @Mock
    private CommandProgressContext progressContext;

    @InjectMocks
    private ValidateWitnessClassCommandHandler handler = new ValidateWitnessClassCommandHandler() {
        @Override
        protected <T> T performBackgroundWork(Supplier<T> work) {
            return work.get();
        }
    };

    @Test
    void aLibraryErrorIsAnsweredErroredWithItsMessage() {
        var inlinedOxsts = mock(InlinedOxsts.class);
        var setup = mock(VerificationSetup.Ready.class);
        var portfolio = mock(VerificationPortfolio.class);
        var verifier = mock(SemantifyrVerifier.class);
        var exception = new LocatedDiagnosticException(List.of(), "behavior exhibits two states");
        when(serverSettings.resolveVerification(PORTFOLIO_ID, access)).thenReturn(setup);
        when(setup.portfolio()).thenReturn(portfolio);
        when(portfolio.getId()).thenReturn(PORTFOLIO_ID);
        when(setup.verifier(semantifyrVerifierFactory)).thenReturn(verifier);
        when(verifier.verify(inlinedOxsts, progressContext, null)).thenThrow(exception);

        var result = handler.execute(
                new VerifyInlinedOxstsCommandParams(inlinedOxsts, PORTFOLIO_ID), access, progressContext);

        assertThat(result).isEqualTo(WitnessValidationResult.errored("behavior exhibits two states", PORTFOLIO_ID));
    }
}
