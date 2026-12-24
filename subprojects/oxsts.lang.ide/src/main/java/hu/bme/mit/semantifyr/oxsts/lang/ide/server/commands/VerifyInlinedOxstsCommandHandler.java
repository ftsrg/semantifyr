/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server.commands;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException;
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings;
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup;
import hu.bme.mit.semantifyr.lang.ide.server.commands.AbstractCommandHandler;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandProgressContext;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseRequest;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult;
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory;
import hu.bme.mit.semantifyr.verifier.VerificationOutcome;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.eclipse.xtext.util.CancelIndicator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VerifyInlinedOxstsCommandHandler
        extends AbstractCommandHandler<VerificationCaseRequest, VerifyInlinedOxstsCommandParams> {

    private static final Logger LOGGER = LoggerFactory.getLogger(VerifyInlinedOxstsCommandHandler.class);

    @Inject
    protected OxstsQualifiedNameProvider oxstsQualifiedNameProvider;

    @Inject
    protected ServerSettings serverSettings;

    @Inject
    protected SemantifyrVerifierFactory semantifyrVerifierFactory;

    @Override
    public String getId() {
        return "oxsts.inlined.verify";
    }

    @Override
    public String getTitle() {
        return "Verify inlined oxsts";
    }

    @Override
    public List<Object> serializeArguments(VerifyInlinedOxstsCommandParams arguments) {
        return List.of(
                VerificationCaseRequest.fromLocation(getLocation(arguments.inlinedOxsts()), arguments.portfolioId()));
    }

    @Override
    protected Class<VerificationCaseRequest> getRequestType() {
        return VerificationCaseRequest.class;
    }

    @Override
    protected VerifyInlinedOxstsCommandParams resolveArgument(
            VerificationCaseRequest request, ILanguageServerAccess access, CancelIndicator cancelIndicator) {
        var element = getElement(access, request.toLocation());
        return new VerifyInlinedOxstsCommandParams((InlinedOxsts) element, request.portfolio());
    }

    @Override
    protected Object execute(
            VerifyInlinedOxstsCommandParams arguments,
            ILanguageServerAccess access,
            CommandProgressContext progressContext) {
        progressContext.begin("Verifying inlined oxsts", "Initializing");

        var inlinedOxsts = arguments.inlinedOxsts();
        return switch (serverSettings.resolveVerification(arguments.portfolioId(), access)) {
            case VerificationSetup.UnknownPortfolio unknown ->
                VerificationCaseResult.errored(unknown.message(), unknown.portfolioId());
            case VerificationSetup.Ready setup ->
                performBackgroundWork(() -> {
                    try {
                        var verifier = setup.verifier(semantifyrVerifierFactory);

                        progressContext.checkIsCancelled();
                        VerificationOutcome outcome = runBlocking(
                                continuation -> verifier.verify(inlinedOxsts, progressContext, continuation));
                        LOGGER.info(
                                "LSP verify {}", outcome.getReport().getResult().getVerdict());
                        return VerificationCaseResult.fromOutcome(outcome, null);
                    } catch (CancellationException _) {
                        LOGGER.info("Verification cancelled");
                        return VerificationCaseResult.cancelled(
                                VerificationStatus.CANCELLED_MESSAGE,
                                setup.portfolio().getId());
                    } catch (LocatedDiagnosticException exception) {
                        LOGGER.info("Verification refused: {}", exception.getMessage());
                        return VerificationCaseResult.errored(
                                exception,
                                oxstsQualifiedNameProvider,
                                setup.portfolio().getId());
                    } catch (Exception e) {
                        LOGGER.warn("Verification threw {}", e.getClass().getSimpleName(), e);
                        return VerificationCaseResult.errored(
                                e.toString(), setup.portfolio().getId());
                    }
                });
        };
    }
}
