/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig;
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig;
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment;
import hu.bme.mit.semantifyr.lang.ide.server.wire.ArtifactsLocation;
import hu.bme.mit.semantifyr.lang.ide.server.wire.ServerSettingsPayload;
import hu.bme.mit.semantifyr.portfolios.StandardPortfolioProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.junit.jupiter.api.Test;

class ServerSettingsTest {

    private static final ILanguageServerAccess ACCESS = mock(ILanguageServerAccess.class);

    private static String portfolioIn(ServerSettings settings) {
        return ((VerificationSetup.Ready) settings.resolveVerification(null, ACCESS))
                .portfolio()
                .getId();
    }

    @Test
    void defaultsAreApplied() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(300));
        assertThat(portfolioIn(settings)).isEqualTo("smart");
        assertThat(settings.resolveArtifactConfig()).isEqualTo(ArtifactConfig.ALL);
        assertThat(settings.resolveOptimizationConfig()).isSameAs(OptimizationConfig.Companion.getALL());
    }

    @Test
    void aNestedJsonPayloadOverridesTheSpecifiedFields() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(JsonParser.parseString("""
                {
                  "portfolio": "theta",
                  "timeoutSeconds": 42,
                  "theta": {"executor": "docker", "dockerImage": "example:1"},
                  "artifacts": {"location": "workspace", "preset": "debug"},
                  "optimization": {"level": "none"}
                }
                """));
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(42));
        assertThat(portfolioIn(settings)).isEqualTo("theta");
        assertThat(settings.resolveArtifactConfig()).isEqualTo(ArtifactConfig.DEBUG);
        assertThat(settings.resolveOptimizationConfig()).isSameAs(OptimizationConfig.Companion.getNONE());
    }

    @Test
    void unspecifiedFieldsKeepTheirValue() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(JsonParser.parseString("{\"timeoutSeconds\": 7}"));
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(7));
        assertThat(portfolioIn(settings)).isEqualTo("smart");
    }

    @Test
    void aBlankPortfolioIsTheDefaultPortfolio() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(new ServerSettingsPayload("", null, null, null, null));

        assertThat(portfolioIn(settings)).isEqualTo("smart");
    }

    @Test
    void anUnknownPortfolioSetOrAskedForIsResolvedAsUnknownNamingIt() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(new ServerSettingsPayload("bogus", null, null, null, null));

        assertThat(settings.resolveVerification(null, ACCESS))
                .isEqualTo(new VerificationSetup.UnknownPortfolio("bogus"));
        assertThat(settings.resolveVerification("asked", ACCESS))
                .isEqualTo(new VerificationSetup.UnknownPortfolio("asked"));
    }

    @Test
    void theSemantifyrWrapperIsUnwrapped() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(JsonParser.parseString("{\"semantifyr\": {\"timeoutSeconds\": 11}}"));
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(11));
    }

    @Test
    void anUnknownArtifactsLocationDoesNotFailAndOtherFieldsStillApply() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        assertThatCode(() -> settings.apply(
                        JsonParser.parseString("{\"artifacts\": {\"location\": \"bogus\", \"preset\": \"none\"}}")))
                .doesNotThrowAnyException();
        assertThat(settings.resolveArtifactConfig()).isEqualTo(ArtifactConfig.NONE);
    }

    @Test
    void aNonObjectPayloadIsIgnored() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(JsonParser.parseString("42"));
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(300));
    }

    @Test
    void aNullOrEmptyPayloadIsIgnored() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply((JsonElement) null);
        settings.apply(JsonParser.parseString("null"));
        settings.apply(JsonParser.parseString("{}"));
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(300));
    }

    @Test
    void aTypedPayloadAppliesDirectly() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(new ServerSettingsPayload("theta", 99L, null, null, null));
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(99));
        assertThat(portfolioIn(settings)).isEqualTo("theta");
        assertThat(settings.resolveArtifactConfig()).isEqualTo(ArtifactConfig.ALL);
    }

    @Test
    void applyingAPayloadReplacesAllSettings() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        settings.apply(new ServerSettingsPayload("theta", 99L, null, null, null));
        settings.apply(new ServerSettingsPayload(
                null, null, null, new ServerSettingsPayload.Artifacts(ArtifactsLocation.WORKSPACE, null), null));
        assertThat(portfolioIn(settings)).isEqualTo("smart");
        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(300));
    }

    @Test
    void unchangedSettingsShareOneExecutionEnvironment() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        ExecutionEnvironment environment = settings.resolveExecutionEnvironment();

        settings.apply(new ServerSettingsPayload("theta", 99L, null, null, null));

        assertThat(settings.resolveExecutionEnvironment()).isSameAs(environment);
    }

    @Test
    void changedThetaSettingsBuildANewExecutionEnvironment() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        ExecutionEnvironment environment = settings.resolveExecutionEnvironment();

        settings.apply(new ServerSettingsPayload(
                null, null, new ServerSettingsPayload.Theta("docker", "example:1"), null, null));
        ExecutionEnvironment changed = settings.resolveExecutionEnvironment();

        assertThat(changed).isNotSameAs(environment);
        assertThat(settings.resolveExecutionEnvironment()).isSameAs(changed);
    }

    @Test
    void aBlankDockerImageIsTheDefaultImage() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());
        ExecutionEnvironment environment = settings.resolveExecutionEnvironment();

        settings.apply(new ServerSettingsPayload(null, null, new ServerSettingsPayload.Theta(null, ""), null, null));

        assertThat(settings.resolveExecutionEnvironment()).isSameAs(environment);
    }

    @Test
    void temporaryArtifactsShareOneDirectoryPerServer() {
        ServerSettings settings = new ServerSettings(new StandardPortfolioProvider());

        Path first = settings.resolveArtifactOutputDirectory(null);
        Path second = settings.resolveArtifactOutputDirectory(null);

        assertThat(first).isEqualTo(second);
        assertThat(Files.isDirectory(first)).isTrue();
        assertThat(new ServerSettings(new StandardPortfolioProvider()).resolveArtifactOutputDirectory(null))
                .isNotEqualTo(first);
    }
}
