/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.google.inject.Injector;
import hu.bme.mit.semantifyr.frontends.gamma.GammaFrontend;
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationCase;
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration;
import hu.bme.mit.semantifyr.lang.ide.server.OxstsInjector;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus;
import hu.bme.mit.semantifyr.lang.ide.server.wire.WitnessValidationResult;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GammaCommandHandlerCancellationTest {

    private static final String CASE_NAME = "example.Lights";

    private static final String PORTFOLIO_ID = "theta";

    @Mock
    private GammaVerificationCaseDiscoverer gammaDiscoverer;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ServerSettings serverSettings;

    @Mock
    private Injector gammaInjector;

    @Mock
    private OxstsInjector oxstsInjector;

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

    @Mock
    private Injector oxstsInjectorInstance;

    @BeforeEach
    void setUp() {
        when(gammaDiscoverer.mapDeclaration(caseDeclaration))
                .thenReturn(new GammaVerificationCase(CASE_NAME, caseDeclaration));
        when(serverSettings.resolvePortfolio(PORTFOLIO_ID)).thenReturn(portfolio);
        when(portfolio.getId()).thenReturn(PORTFOLIO_ID);
        when(oxstsInjector.get()).thenReturn(oxstsInjectorInstance);
    }

    @Test
    void aVerificationCancelledWhileTheFrontendRunsIsAnsweredCancelled() {
        var handler = new VerifyGammaCaseCommandHandler() {
            @Override
            protected <T> T performBackgroundWork(Supplier<T> work) {
                return work.get();
            }
        };
        handler.gammaDiscoverer = gammaDiscoverer;
        handler.serverSettings = serverSettings;
        handler.gammaInjector = gammaInjector;
        handler.oxstsInjector = oxstsInjector;

        try (var ignored = frontendBuiltByTheHandler()) {
            when(frontend.verify(any(), any(), null)).thenThrow(new CancellationException());

            var result = handler.execute(
                    new VerifyGammaCommandParams(caseDeclaration, PORTFOLIO_ID), access, progressContext);

            assertThat(result)
                    .isEqualTo(VerificationCaseResult.cancelled(VerificationStatus.CANCELLED_MESSAGE, PORTFOLIO_ID));
        }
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
        handler.gammaInjector = gammaInjector;
        handler.oxstsInjector = oxstsInjector;

        try (var ignored = frontendBuiltByTheHandler()) {
            when(frontend.validateWitness(any(), any(), any(), any(), null)).thenThrow(new CancellationException());

            var result = handler.execute(
                    new ValidateWitnessCommandParams(caseDeclaration, PORTFOLIO_ID, "file:///witness.json"),
                    access,
                    progressContext);

            assertThat(result)
                    .isEqualTo(WitnessValidationResult.cancelled(VerificationStatus.CANCELLED_MESSAGE, PORTFOLIO_ID));
        }
    }

    private MockedStatic<GammaFrontend> frontendBuiltByTheHandler() {
        var builder = mock(GammaFrontend.Builder.class, RETURNS_SELF);
        when(builder.build()).thenReturn(frontend);
        var frontendStatic = mockStatic(GammaFrontend.class);
        frontendStatic.when(GammaFrontend::builder).thenReturn(builder);
        return frontendStatic;
    }
}
