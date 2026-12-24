/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

import static hu.bme.mit.semantifyr.backends.theta.executor.ThetaXstsExecutorKt.THETA_DEFAULT_IMAGE;
import static hu.bme.mit.semantifyr.backends.theta.executor.ThetaXstsExecutorKt.ThetaExecutorKey;
import static java.util.Objects.requireNonNullElse;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorChoice;
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaXstsExecutor;
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig;
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactPreset;
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig;
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset;
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment;
import hu.bme.mit.semantifyr.lang.ide.server.wire.ArtifactsLocation;
import hu.bme.mit.semantifyr.lang.ide.server.wire.ServerSettingsPayload;
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider;
import hu.bme.mit.semantifyr.portfolios.PortfoliosResponse;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Lazy;
import kotlin.LazyKt;
import org.eclipse.lsp4j.InitializeParams;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Singleton
public class ServerSettings {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServerSettings.class);
    private static final Gson GSON = new Gson();

    private static final String WORKSPACE_ARTIFACTS_SUBDIRECTORY = ".artifacts";
    private static final String SETTINGS_SECTION = "semantifyr";

    private record ThetaEnvironment(ServerSettingsPayload.Theta theta, ExecutionEnvironment environment) {}

    private final PortfolioProvider portfolioProvider;

    private final ServerSettingsPayload defaults;

    private final AtomicReference<ServerSettingsPayload> effective;

    private final AtomicReference<ThetaEnvironment> executionEnvironment = new AtomicReference<>();

    // one directory per server, so a later command finds what an earlier one wrote, as gamma.witness.validate does
    private final Lazy<Path> temporaryArtifactDirectory = LazyKt.lazy(ServerSettings::createTemporaryArtifactDirectory);

    @Inject
    public ServerSettings(PortfolioProvider portfolioProvider) {
        this.portfolioProvider = portfolioProvider;
        defaults = new ServerSettingsPayload(
                portfolioProvider.getDefaultPortfolio().getId(),
                SemantifyrVerifier.DEFAULT_TIMEOUT_SECONDS,
                new ServerSettingsPayload.Theta(ThetaExecutorChoice.Auto.getWireName(), THETA_DEFAULT_IMAGE),
                new ServerSettingsPayload.Artifacts(ArtifactsLocation.TEMPORARY, ArtifactPreset.All.getWireName()),
                new ServerSettingsPayload.Optimization(OptimizationPreset.All.getWireName()));
        effective = new AtomicReference<>(defaults);
    }

    public void apply(JsonElement payload) {
        if (payload == null || payload.isJsonNull()) {
            return;
        }
        if (!(payload instanceof JsonObject root)) {
            LOGGER.warn("Ignoring non-object LSP settings payload: {}", payload);
            return;
        }
        JsonObject section =
                root.has(SETTINGS_SECTION) && root.get(SETTINGS_SECTION).isJsonObject()
                        ? root.getAsJsonObject(SETTINGS_SECTION)
                        : root;
        apply(GSON.fromJson(section, ServerSettingsPayload.class));
    }

    public void apply(ServerSettingsPayload payload) {
        if (payload == null) {
            return;
        }
        ServerSettingsPayload next = withDefaults(payload);
        effective.set(next);
        LOGGER.info("LSP settings applied: {}", next);
    }

    private ServerSettingsPayload withDefaults(ServerSettingsPayload payload) {
        ServerSettingsPayload.Theta theta = payload.theta();
        ServerSettingsPayload.Artifacts artifacts = payload.artifacts();
        ServerSettingsPayload.Optimization optimization = payload.optimization();
        return new ServerSettingsPayload(
                orDefault(payload.portfolio(), defaults.portfolio()),
                requireNonNullElse(payload.timeoutSeconds(), defaults.timeoutSeconds()),
                new ServerSettingsPayload.Theta(
                        requireNonNullElse(
                                theta != null ? theta.executor() : null,
                                defaults.theta().executor()),
                        orDefault(
                                theta != null ? theta.dockerImage() : null,
                                defaults.theta().dockerImage())),
                new ServerSettingsPayload.Artifacts(
                        requireNonNullElse(
                                artifacts != null ? artifacts.location() : null,
                                defaults.artifacts().location()),
                        requireNonNullElse(
                                artifacts != null ? artifacts.preset() : null,
                                defaults.artifacts().preset())),
                new ServerSettingsPayload.Optimization(requireNonNullElse(
                        optimization != null ? optimization.level() : null,
                        defaults.optimization().level())));
    }

    private static String orDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value;
    }

    public VerificationSetup resolveVerification(String portfolioIdOverride, ILanguageServerAccess access) {
        String id = orDefault(portfolioIdOverride, effective.get().portfolio());
        VerificationPortfolio portfolio = portfolioProvider.byIdOrNull(id);
        if (portfolio == null) {
            return new VerificationSetup.UnknownPortfolio(id);
        }
        return new VerificationSetup.Ready(
                portfolio,
                resolveExecutionEnvironment(),
                resolveTimeout(),
                resolveArtifactConfig(),
                resolveArtifactOutputDirectory(access),
                resolveOptimizationConfig());
    }

    public PortfoliosResponse describePortfolios() {
        return PortfoliosResponse.of(
                portfolioProvider.getPortfolios(),
                portfolioProvider.getDefaultPortfolio(),
                resolveExecutionEnvironment());
    }

    public Duration resolveTimeout() {
        return Duration.ofSeconds(effective.get().timeoutSeconds());
    }

    public ExecutionEnvironment resolveExecutionEnvironment() {
        ServerSettingsPayload.Theta theta = effective.get().theta();
        return executionEnvironment
                .updateAndGet(current -> current != null && current.theta().equals(theta)
                        ? current
                        : new ThetaEnvironment(theta, buildExecutionEnvironment(theta)))
                .environment();
    }

    private static ExecutionEnvironment buildExecutionEnvironment(ServerSettingsPayload.Theta theta) {
        ThetaExecutorChoice choice = thetaExecutorChoice(theta.executor());
        return ExecutionEnvironment.builder()
                .put(ThetaExecutorKey, () -> ThetaXstsExecutor.Companion.of(choice, theta.dockerImage()))
                .build();
    }

    private static ThetaExecutorChoice thetaExecutorChoice(String wireName) {
        ThetaExecutorChoice choice = ThetaExecutorChoice.Companion.byWireNameOrNull(wireName);
        if (choice == null) {
            LOGGER.warn("Unknown Theta executor '{}', using auto", wireName);
            return ThetaExecutorChoice.Auto;
        }
        return choice;
    }

    public ArtifactConfig resolveArtifactConfig() {
        String wireName = effective.get().artifacts().preset();
        ArtifactPreset preset = ArtifactPreset.Companion.byWireNameOrNull(wireName);
        if (preset == null) {
            LOGGER.warn("Unknown artifacts preset '{}', using {}", wireName, ArtifactPreset.All.getWireName());
            return ArtifactPreset.All.getConfig();
        }
        return preset.getConfig();
    }

    public boolean keepsTemporaryArtifacts() {
        return effective.get().artifacts().location() == ArtifactsLocation.TEMPORARY;
    }

    public Path resolveArtifactOutputDirectory(ILanguageServerAccess access) {
        return switch (effective.get().artifacts().location()) {
            case WORKSPACE -> workspaceArtifactDirectory(access);
            case TEMPORARY -> temporaryArtifactDirectory.getValue();
        };
    }

    public boolean isArtifact(ILanguageServerAccess access, String uri) {
        var parsed = URI.create(uri);
        if (!"file".equals(parsed.getScheme())) {
            return false;
        }
        var path = Path.of(parsed);
        var workspaceRoot = workspaceRootOrNull(access);
        return (workspaceRoot != null && path.startsWith(workspaceRoot.resolve(WORKSPACE_ARTIFACTS_SUBDIRECTORY)))
                || (temporaryArtifactDirectory.isInitialized()
                        && path.startsWith(temporaryArtifactDirectory.getValue()));
    }

    private Path workspaceArtifactDirectory(ILanguageServerAccess access) {
        Path workspaceRoot = workspaceRootOrNull(access);
        if (workspaceRoot == null) {
            LOGGER.warn("artifacts.location=workspace but no workspace root is available, using a temporary directory");
            return temporaryArtifactDirectory.getValue();
        }
        Path artifactDirectory = workspaceRoot.resolve(WORKSPACE_ARTIFACTS_SUBDIRECTORY);
        try {
            Files.createDirectories(artifactDirectory);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create workspace artifact directory " + artifactDirectory, e);
        }
        return artifactDirectory;
    }

    private static Path workspaceRootOrNull(ILanguageServerAccess access) {
        InitializeParams params = access.getInitializeParams();
        if (params == null) {
            return null;
        }
        String rootUri = params.getRootUri();
        if (rootUri == null || rootUri.isBlank()) {
            return null;
        }
        try {
            return Path.of(URI.create(rootUri));
        } catch (RuntimeException e) {
            LOGGER.warn("Workspace rootUri '{}' is not a usable file path: {}", rootUri, e.getMessage());
            return null;
        }
    }

    private static Path createTemporaryArtifactDirectory() {
        Path directory;
        try {
            directory = Files.createTempDirectory("semantifyr-");
        } catch (IOException e) {
            throw new RuntimeException("Failed to create temporary directory for artifacts", e);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteRecursively(directory)));
        return directory;
    }

    private static void deleteRecursively(Path directory) {
        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder())
                    .forEach(path -> path.toFile().delete());
        } catch (IOException e) {
            LOGGER.warn("Failed to delete the temporary artifact directory {}", directory, e);
        }
    }

    public OptimizationConfig resolveOptimizationConfig() {
        String wireName = effective.get().optimization().level();
        OptimizationPreset preset = OptimizationPreset.Companion.byWireNameOrNull(wireName);
        if (preset == null) {
            LOGGER.warn("Unknown optimization level '{}', using {}", wireName, OptimizationPreset.All.getWireName());
            return OptimizationPreset.All.getConfig();
        }
        return preset.getConfig();
    }
}
