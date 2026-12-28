/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException;
import hu.bme.mit.semantifyr.frontends.gamma.GammaFrontend;
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationCase;
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus;
import hu.bme.mit.semantifyr.lang.ide.server.wire.WitnessValidationResult;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GammaCommandHandlerTest {

    private static final String CASE_NAME = "example.Lights";

    private static final String PORTFOLIO_ID = "theta";

    @Mock
    private GammaVerificationCaseDiscoverer gammaDiscoverer;

    @Mock
    private ServerSettings serverSettings;

    @Mock
    private GammaFrontendFactory gammaFrontendFactory;

    @Mock
    private ILanguageServerAccess access;

    @Mock
    private CommandProgressContext progressContext;

    @Mock
    private VerificationCaseDeclaration caseDeclaration;

    @Mock
    private VerificationPortfolio portfolio;

    @Mock
    private GammaFrontend frontend;

    @BeforeEach
    void setUp() {
        when(gammaDiscoverer.mapDeclaration(caseDeclaration))
                .thenReturn(new GammaVerificationCase(CASE_NAME, caseDeclaration));
        var setup = new VerificationSetup.Ready(portfolio, null, null, null, null, null);
        when(serverSettings.resolveVerification(PORTFOLIO_ID, access)).thenReturn(setup);
        when(portfolio.getId()).thenReturn(PORTFOLIO_ID);
        when(gammaFrontendFactory.create(setup)).thenReturn(frontend);
    }

    private VerifyGammaCaseCommandHandler verifyHandler() {
        var handler = new VerifyGammaCaseCommandHandler() {
            @Override
            protected <T> T performBackgroundWork(Supplier<T> work) {
                return work.get();
            }
        };
        handler.gammaDiscoverer = gammaDiscoverer;
        handler.serverSettings = serverSettings;
        handler.gammaFrontendFactory = gammaFrontendFactory;
        return handler;
    }

    @Test
    void aVerificationCancelledWhileTheFrontendRunsIsAnsweredCancelled() {
        when(frontend.verify(any(), any(), null)).thenThrow(new CancellationException());

        var result = verifyHandler()
                .execute(new VerifyGammaCommandParams(caseDeclaration, PORTFOLIO_ID), access, progressContext);

        assertThat(result)
                .isEqualTo(VerificationCaseResult.cancelled(VerificationStatus.CANCELLED_MESSAGE, PORTFOLIO_ID));
    }

    @Test
    void aCaseTheLibraryRefusesIsAnsweredWithTheMessageAlone() {
        var message = "Lights.gamma:7: This channel connects an instance to itself";
        when(frontend.verify(any(), any(), null)).thenThrow(new LocatedDiagnosticException(List.of(), message));

        var result = verifyHandler()
                .execute(new VerifyGammaCommandParams(caseDeclaration, PORTFOLIO_ID), access, progressContext);

        assertThat(result).isEqualTo(VerificationCaseResult.errored(message, PORTFOLIO_ID));
    }

    @Test
    void aWitnessValidationCancelledWhileTheFrontendRunsIsAnsweredCancelled() {
        var handler = new ValidateWitnessGammaCommandHandler() {
            @Override
            protected <T> T performBackgroundWork(Supplier<T> work) {
                return work.get();
            }
        };
        handler.gammaDiscoverer = gammaDiscoverer;
        handler.serverSettings = serverSettings;
        handler.gammaFrontendFactory = gammaFrontendFactory;

        when(frontend.validateWitness(any(), any(), any(), any(), null)).thenThrow(new CancellationException());

        var result = handler.execute(
                new ValidateWitnessCommandParams(caseDeclaration, PORTFOLIO_ID, "file:///witness.json"),
                access,
                progressContext);

        assertThat(result)
                .isEqualTo(WitnessValidationResult.cancelled(VerificationStatus.CANCELLED_MESSAGE, PORTFOLIO_ID));
    }
}
