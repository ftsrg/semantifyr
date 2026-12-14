/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.ide.server.commands;

import com.google.inject.Inject;
import com.google.inject.Injector;
import hu.bme.mit.semantifyr.frontends.gamma.GammaFrontend;
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationResult;
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration;
import hu.bme.mit.semantifyr.lang.ide.server.OxstsInjector;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.UnknownPortfolioException;
import hu.bme.mit.semantifyr.lang.ide.server.commands.AbstractCommandHandler;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseRequest;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.eclipse.xtext.util.CancelIndicator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VerifyGammaCaseCommandHandler
        extends AbstractCommandHandler<VerificationCaseRequest, VerifyGammaCommandParams> {

    private static final Logger LOGGER = LoggerFactory.getLogger(VerifyGammaCaseCommandHandler.class);

    @Inject
    protected GammaVerificationCaseDiscoverer gammaDiscoverer;

    @Inject
    protected ServerSettings serverSettings;

    @Inject
    protected Injector gammaInjector;

    @Inject
    protected OxstsInjector oxstsInjector;

    @Override
    public String getId() {
        return "gamma.case.verify";
    }

    @Override
    public String getTitle() {
        return "Verify";
    }

    @Override
    public List<Object> serializeArguments(VerifyGammaCommandParams arguments) {
        return List.of(VerificationCaseRequest.fromLocation(
                getLocation(arguments.caseDeclaration()), arguments.portfolioId()));
    }

    @Override
    protected Class<VerificationCaseRequest> getRequestType() {
        return VerificationCaseRequest.class;
    }

    @Override
    protected VerifyGammaCommandParams resolveArgument(
            VerificationCaseRequest request, ILanguageServerAccess access, CancelIndicator cancelIndicator) {
        var element = getElement(access, request.toLocation());
        return new VerifyGammaCommandParams((VerificationCaseDeclaration) element, request.portfolio());
    }

    @Override
    protected Object execute(
            VerifyGammaCommandParams arguments, ILanguageServerAccess access, CommandProgressContext progressContext) {
        var caseDeclaration = arguments.caseDeclaration();
        var gammaCase = gammaDiscoverer.mapDeclaration(caseDeclaration);
        progressContext.begin(
                "Verifying Gamma case " + gammaCase.getQualifiedName(), "Compiling Gamma to the Semantifyr Language");

        LOGGER.info("LSP verification request for Gamma case '{}'", gammaCase.getQualifiedName());

        VerificationPortfolio portfolio;
        try {
            portfolio = serverSettings.resolvePortfolio(arguments.portfolioId());
        } catch (UnknownPortfolioException e) {
            return VerificationCaseResult.errored(e.getMessage(), e.getPortfolioId());
        }
        var outputDirectory = serverSettings.resolveArtifactOutputDirectory(access);

        return performBackgroundWork(() -> {
            try {
                var frontend = new GammaFrontend.Builder()
                        .gammaInjector(gammaInjector)
                        .oxstsInjector(oxstsInjector.get())
                        .portfolio(portfolio)
                        .environment(serverSettings.resolveExecutionEnvironment())
                        .timeout(serverSettings.resolveTimeout())
                        .artifacts(serverSettings.resolveArtifactConfig())
                        .outputDirectory(outputDirectory)
                        .optimization(serverSettings.resolveOptimizationConfig())
                        .build();

                progressContext.checkIsCancelled();

                GammaVerificationResult gammaResult =
                        runBlocking(continuation -> frontend.verify(gammaCase, progressContext, continuation));
                LOGGER.info(
                        "LSP verify '{}' -> {}",
                        gammaCase.getQualifiedName(),
                        gammaResult.getOutcome().getReport().getResult().getVerdict());

                return toCaseResult(gammaResult);
            } catch (CancellationException _) {
                LOGGER.info("LSP verify '{}' cancelled", gammaCase.getQualifiedName());
                return VerificationCaseResult.cancelled(VerificationStatus.CANCELLED_MESSAGE, portfolio.getId());
            } catch (Exception e) {
                LOGGER.error(
                        "LSP verify '{}' threw {}",
                        gammaCase.getQualifiedName(),
                        e.getClass().getSimpleName(),
                        e);
                return VerificationCaseResult.errored(e.toString(), portfolio.getId());
            }
        });
    }

    private static VerificationCaseResult toCaseResult(GammaVerificationResult gammaResult) {
        var witness = gammaResult.getWitness();
        var tracePath = witness == null ? null : witness.getGammaTracePath();
        return VerificationCaseResult.fromOutcome(gammaResult.getOutcome(), tracePath);
    }
}
