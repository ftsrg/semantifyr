/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic;
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException;
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig;
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig;
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader;
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrModelContext;
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment;
import hu.bme.mit.semantifyr.lang.ide.server.OpenDocumentTexts;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory;
import hu.bme.mit.semantifyr.verifier.VerificationCase;
import hu.bme.mit.semantifyr.verifier.VerificationOutcome;
import hu.bme.mit.semantifyr.verifier.VerificationReport;
import hu.bme.mit.semantifyr.verifier.VerificationResult;
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VerifyClassCommandHandlerTest {

    private static final String CASE_NAME = "example::lights::GreenIsReachable";

    private static final String PORTFOLIO_ID = "theta";

    private static final Path OUTPUT_DIRECTORY = Path.of("artifacts");

    private static final Duration TIMEOUT = Duration.ofSeconds(7);

    private static final OptimizationConfig OPTIMIZATION = OptimizationConfig.Companion.getNONE();

    @Mock
    private OxstsQualifiedNameProvider oxstsQualifiedNameProvider;

    @Mock
    private SemantifyrLoader semantifyrLoader;

    @Mock
    private OpenDocumentTexts openDocumentTexts;

    @Mock
    private VerificationCaseDiscoverer verificationCaseDiscoverer;

    @Mock
    private ServerSettings serverSettings;

    @Mock
    private SemantifyrVerifierFactory semantifyrVerifierFactory;

    @Mock
    private ILanguageServerAccess access;

    @Mock
    private CommandProgressContext progressContext;

    @InjectMocks
    private VerifyClassCommandHandler handler = new VerifyClassCommandHandler() {
        @Override
        protected <T> T performBackgroundWork(Supplier<T> work) {
            return work.get();
        }
    };

    private ClassDeclaration classDeclaration;

    private SemantifyrModelContext clone;

    private VerificationPortfolio portfolio;

    private ExecutionEnvironment environment;

    private SemantifyrVerifier verifier;

    @BeforeEach
    void setUp() {
        classDeclaration = mock(ClassDeclaration.class);
        var resource = mock(Resource.class);
        var resourceSet = mock(ResourceSet.class);
        var openTexts = Map.of(URI.createURI("file:///workspace/lights.semantifyr"), "package example::lights");
        clone = mock(SemantifyrModelContext.class);
        portfolio = mock(VerificationPortfolio.class);
        environment = mock(ExecutionEnvironment.class);
        verifier = mock(SemantifyrVerifier.class);
        when(oxstsQualifiedNameProvider.getFullyQualifiedNameString(classDeclaration))
                .thenReturn(CASE_NAME);
        when(classDeclaration.eResource()).thenReturn(resource);
        when(resource.getResourceSet()).thenReturn(resourceSet);
        when(openDocumentTexts.of(resourceSet)).thenReturn(openTexts);
        when(semantifyrLoader.fromResourceSet(resourceSet, openTexts)).thenReturn(clone);
    }

    private void stubTheRun() {
        when(serverSettings.resolveVerification(PORTFOLIO_ID, access))
                .thenReturn(new VerificationSetup.Ready(
                        portfolio, environment, TIMEOUT, ArtifactConfig.NONE, OUTPUT_DIRECTORY, OPTIMIZATION));
        when(semantifyrVerifierFactory.create(any(), any(), any(), any(), any(), any()))
                .thenReturn(verifier);
    }

    private Object execute(String portfolioId) {
        return handler.execute(new VerifyClassCommandParams(classDeclaration, portfolioId), access, progressContext);
    }

    @Test
    void verificationVerifiesTheCaseOfTheOpenDocumentsWithTheServerSettings() {
        stubTheRun();
        var verificationCase = new VerificationCase(CASE_NAME, mock(ClassDeclaration.class), Set.of());
        var report = mock(VerificationReport.class);
        var outcome = new VerificationOutcome(report, Path.of("report.json"), null);
        when(verificationCaseDiscoverer.findByQualifiedName(clone, CASE_NAME)).thenReturn(verificationCase);
        // null is the continuation, which Mockito leaves out of matching
        when(verifier.verify(verificationCase, progressContext, null)).thenReturn(outcome);
        when(report.getResult()).thenReturn(mock(VerificationResult.class));

        execute(PORTFOLIO_ID);

        verify(semantifyrVerifierFactory)
                .create(portfolio, environment, TIMEOUT, ArtifactConfig.NONE, OUTPUT_DIRECTORY, OPTIMIZATION);
    }

    @Test
    void aVerificationCancelledThroughItsProgressIsAnsweredCancelledWithoutVerifying() {
        stubTheRun();
        doThrow(new CancellationException()).when(progressContext).checkIsCancelled();
        when(portfolio.getId()).thenReturn(PORTFOLIO_ID);

        var result = execute(PORTFOLIO_ID);

        assertThat(result)
                .isEqualTo(VerificationCaseResult.cancelled(VerificationStatus.CANCELLED_MESSAGE, PORTFOLIO_ID));
        verifyNoInteractions(verifier);
    }

    @Test
    void anUnknownPortfolioIsAnsweredErroredNamingItWithoutVerifying() {
        when(serverSettings.resolveVerification("bogus", access))
                .thenReturn(new VerificationSetup.UnknownPortfolio("bogus"));

        var result = (VerificationCaseResult) execute("bogus");

        assertThat(result.status()).isEqualTo(VerificationStatus.ERRORED);
        assertThat(result.message()).contains("'bogus'");
        assertThat(result.portfolioId()).isEqualTo("bogus");
        verifyNoInteractions(semantifyrVerifierFactory);
    }

    @Test
    void aLibraryErrorIsAnsweredErroredWithItsLocatedErrors() {
        stubTheRun();
        var verificationCase = new VerificationCase(CASE_NAME, mock(ClassDeclaration.class), Set.of());
        var diagnostic = mock(LocatedDiagnostic.class);
        when(diagnostic.getLocation()).thenReturn(OxstsFactory.eINSTANCE.createFeatureDeclaration());
        var exception = new LocatedDiagnosticException(List.of(diagnostic), "behavior exhibits two states");
        when(verificationCaseDiscoverer.findByQualifiedName(clone, CASE_NAME)).thenReturn(verificationCase);
        when(verifier.verify(verificationCase, progressContext, null)).thenThrow(exception);
        when(portfolio.getId()).thenReturn(PORTFOLIO_ID);

        var result = (VerificationCaseResult) execute(PORTFOLIO_ID);

        assertThat(result.status()).isEqualTo(VerificationStatus.ERRORED);
        assertThat(result.errors()).hasSize(1);
    }
}
