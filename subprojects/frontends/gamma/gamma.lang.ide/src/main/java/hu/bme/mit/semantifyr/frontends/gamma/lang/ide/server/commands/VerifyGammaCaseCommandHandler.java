/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.ide.server.commands;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException;
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationResult;
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup;
import hu.bme.mit.semantifyr.lang.ide.server.commands.AbstractCommandHandler;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseRequest;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus;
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
    protected GammaFrontendFactory gammaFrontendFactory;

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

        return switch (serverSettings.resolveVerification(arguments.portfolioId(), access)) {
            case VerificationSetup.UnknownPortfolio unknown ->
                VerificationCaseResult.errored(unknown.message(), unknown.portfolioId());
            case VerificationSetup.Ready setup ->
                performBackgroundWork(() -> {
                    try {
                        var frontend = gammaFrontendFactory.create(setup);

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
                        return VerificationCaseResult.cancelled(
                                VerificationStatus.CANCELLED_MESSAGE,
                                setup.portfolio().getId());
                    } catch (LocatedDiagnosticException e) {
                        LOGGER.info("LSP verify '{}' refused: {}", gammaCase.getQualifiedName(), e.getMessage());
                        return VerificationCaseResult.errored(
                                e.getMessage(), setup.portfolio().getId());
                    } catch (Exception e) {
                        LOGGER.error(
                                "LSP verify '{}' threw {}",
                                gammaCase.getQualifiedName(),
                                e.getClass().getSimpleName(),
                                e);
                        return VerificationCaseResult.errored(
                                e.toString(), setup.portfolio().getId());
                    }
                });
        };
    }

    private static VerificationCaseResult toCaseResult(GammaVerificationResult gammaResult) {
        var witness = gammaResult.getWitness();
        var tracePath = witness == null ? null : witness.getGammaTracePath();
        return VerificationCaseResult.fromOutcome(gammaResult.getOutcome(), tracePath);
    }
}
