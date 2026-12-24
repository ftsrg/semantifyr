/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import hu.bme.mit.semantifyr.executor.AvailabilityReport;
import hu.bme.mit.semantifyr.lang.ide.server.callhierarchy.CallHierarchyService;
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandGson;
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.LockingRequestManager;
import hu.bme.mit.semantifyr.lang.ide.server.hierarchy.HierarchyItemData;
import hu.bme.mit.semantifyr.lang.ide.server.hierarchy.TypeHierarchyService;
import hu.bme.mit.semantifyr.lang.ide.server.inlayhints.InlayHintService;
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider;
import hu.bme.mit.semantifyr.portfolios.PortfoliosResponse;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.eclipse.emf.common.util.URI;
import org.eclipse.lsp4j.CallHierarchyIncomingCall;
import org.eclipse.lsp4j.CallHierarchyIncomingCallsParams;
import org.eclipse.lsp4j.CallHierarchyItem;
import org.eclipse.lsp4j.CallHierarchyOutgoingCall;
import org.eclipse.lsp4j.CallHierarchyOutgoingCallsParams;
import org.eclipse.lsp4j.DiagnosticSeverity;
import org.eclipse.lsp4j.DidChangeConfigurationParams;
import org.eclipse.lsp4j.InitializeParams;
import org.eclipse.lsp4j.InlayHintParams;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.SymbolKind;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.TypeHierarchyItem;
import org.eclipse.lsp4j.TypeHierarchySubtypesParams;
import org.eclipse.lsp4j.TypeHierarchySupertypesParams;
import org.eclipse.lsp4j.jsonrpc.services.GenericEndpoint;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.ide.server.WorkspaceManager;
import org.eclipse.xtext.ide.server.concurrent.IRequestManager;
import org.eclipse.xtext.resource.IResourceDescriptions;
import org.eclipse.xtext.resource.IResourceServiceProvider;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.resource.impl.ResourceServiceProviderRegistryImpl;
import org.eclipse.xtext.xbase.lib.Functions.Function2;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ExtendedLanguageServerTest {

    private static final String DOCUMENT = "file:///workspace/model.semantifyr";

    private static final String LIBRARY = "file:///workspace/Library/lamps.semantifyr";

    private static final TextDocumentIdentifier TEXT_DOCUMENT = new TextDocumentIdentifier(DOCUMENT);

    private static final Position POSITION = new Position(1, 2);

    private static final Range RANGE = new Range(new Position(0, 0), new Position(5, 0));

    private final ExecutorService executorService = Executors.newCachedThreadPool();

    private final WorkspaceManager workspaceManager = mock(WorkspaceManager.class);

    private final IResourceServiceProvider language = mock(IResourceServiceProvider.class);

    private final IResourceServiceProvider otherLanguage = mock(IResourceServiceProvider.class);

    private final InlayHintService inlayHintService = mock(InlayHintService.class);

    private final TypeHierarchyService typeHierarchyService = mock(TypeHierarchyService.class);

    private final CallHierarchyService callHierarchyService = mock(CallHierarchyService.class);

    private final XtextResource resource = mock(XtextResource.class);

    private final VerificationPortfolio probed = probedPortfolio();

    private final PortfolioProvider portfolioProvider = new PortfolioProvider() {
        @Override
        public List<VerificationPortfolio> getPortfolios() {
            return List.of(probed);
        }

        @Override
        public VerificationPortfolio getDefaultPortfolio() {
            return probed;
        }
    };

    private final Injector injector = createInjector();

    private final ExtendedLanguageServer server = injector.getInstance(ExtendedLanguageServer.class);

    @AfterEach
    void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    void exactlyTheProvidersSomeLanguageBindsAreAdvertised() {
        when(language.get(InlayHintService.class)).thenReturn(inlayHintService);
        when(otherLanguage.get(TypeHierarchyService.class)).thenReturn(typeHierarchyService);

        var capabilities = server.createServerCapabilities(new InitializeParams());

        assertThat(capabilities.getInlayHintProvider().getLeft()).isTrue();
        assertThat(capabilities.getTypeHierarchyProvider().getLeft()).isTrue();
        assertThat(capabilities.getCallHierarchyProvider().getLeft()).isFalse();
    }

    @Test
    void completionOpensAfterTheBoundTriggerCharacters() {
        var capabilities = server.createServerCapabilities(new InitializeParams());

        assertThat(capabilities.getCompletionProvider().getTriggerCharacters()).containsExactly(".", ":");
    }

    @Test
    void anInfoIsPublishedAsAHint() {
        assertThat(server.toDiagnosticSeverity(Severity.INFO)).isEqualTo(DiagnosticSeverity.Hint);
    }

    @Test
    void theSettingsTheClientInitializesWithAreApplied() throws Exception {
        var params = new InitializeParams();
        params.setRootUri("file:///workspace/");
        params.setInitializationOptions(timeoutSettings());

        server.initialize(params).get(10, TimeUnit.SECONDS);

        assertThat(injector.getInstance(ServerSettings.class).resolveTimeout()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void changedSettingsAreApplied() {
        server.didChangeConfiguration(new DidChangeConfigurationParams(timeoutSettings()));

        assertThat(injector.getInstance(ServerSettings.class).resolveTimeout()).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void anotherRequestIsAnsweredWhileThePortfoliosRequestProbesTheBackends() throws Exception {
        var probing = new CountDownLatch(1);
        var released = new CountDownLatch(1);
        var environment = injector.getInstance(ServerSettings.class).resolveExecutionEnvironment();
        when(probed.availability(environment)).thenAnswer(invocation -> {
            probing.countDown();
            released.await(10, TimeUnit.SECONDS);
            return AvailabilityReport.Available.INSTANCE;
        });

        var portfolios = new GenericEndpoint(server).request("semantifyr/portfolios", null);
        assertThat(probing.await(10, TimeUnit.SECONDS)).isTrue();
        var hints = server.inlayHint(new InlayHintParams(TEXT_DOCUMENT, RANGE)).get(10, TimeUnit.SECONDS);

        assertThat(hints).isEmpty();
        assertThat(portfolios).isNotDone();
        released.countDown();
        var response = (PortfoliosResponse) portfolios.get(10, TimeUnit.SECONDS);
        assertThat(response.getDefaultPortfolio()).isEqualTo(probed.getId());
    }

    @Test
    void aLanguageWithoutTheServiceHasNoHintsAndNeverReadsTheDocument() throws Exception {
        var hints = server.inlayHint(new InlayHintParams(TEXT_DOCUMENT, RANGE)).get(10, TimeUnit.SECONDS);

        assertThat(hints).isEmpty();
        verify(workspaceManager, never()).doRead(any(URI.class), any());
    }

    @Test
    void aDocumentWithoutAResourceHasNoHints() throws Exception {
        when(language.get(InlayHintService.class)).thenReturn(inlayHintService);
        when(workspaceManager.doRead(any(URI.class), any())).thenAnswer(invocation -> {
            Function2<Object, XtextResource, Object> work = invocation.getArgument(1);
            return work.apply(null, null);
        });

        var hints = server.inlayHint(new InlayHintParams(TEXT_DOCUMENT, RANGE)).get(10, TimeUnit.SECONDS);

        assertThat(hints).isEmpty();
        verify(inlayHintService, never()).computeInlayHints(any(), any(), any(), any());
    }

    @Test
    void supertypesAreComputedInTheDocumentTheItemWasPreparedIn() throws Exception {
        var item = typeHierarchyItem();
        var supertype = typeHierarchyItem();
        when(language.get(TypeHierarchyService.class)).thenReturn(typeHierarchyService);
        readsDocument();
        when(typeHierarchyService.supertypes(resource, item)).thenReturn(List.of(supertype));

        var supertypes = server.typeHierarchySupertypes(new TypeHierarchySupertypesParams(item))
                .get(10, TimeUnit.SECONDS);

        assertThat(supertypes).containsExactly(supertype);
        verify(workspaceManager).doRead(eq(URI.createURI(DOCUMENT)), any());
    }

    @Test
    void subtypesAreComputedInTheDocumentTheItemWasPreparedIn() throws Exception {
        var item = typeHierarchyItem();
        var subtype = typeHierarchyItem();
        when(language.get(TypeHierarchyService.class)).thenReturn(typeHierarchyService);
        readsDocument();
        when(typeHierarchyService.subtypes(resource, item)).thenReturn(List.of(subtype));

        var subtypes = server.typeHierarchySubtypes(new TypeHierarchySubtypesParams(item))
                .get(10, TimeUnit.SECONDS);

        assertThat(subtypes).containsExactly(subtype);
        verify(workspaceManager).doRead(eq(URI.createURI(DOCUMENT)), any());
    }

    @Test
    void incomingCallsAreSearchedInTheWorkspaceIndexFromTheDocumentTheItemWasPreparedIn() throws Exception {
        var item = callHierarchyItem();
        var call = new CallHierarchyIncomingCall(callHierarchyItem(), List.of());
        var index = mock(IResourceDescriptions.class);
        when(language.get(CallHierarchyService.class)).thenReturn(callHierarchyService);
        when(workspaceManager.getIndex()).thenReturn(index);
        readsDocument();
        when(callHierarchyService.incomingCalls(eq(resource), eq(item), any(), eq(index), any()))
                .thenReturn(List.of(call));

        var calls = server.callHierarchyIncomingCalls(new CallHierarchyIncomingCallsParams(item))
                .get(10, TimeUnit.SECONDS);

        assertThat(calls).containsExactly(call);
        verify(workspaceManager).doRead(eq(URI.createURI(DOCUMENT)), any());
    }

    @Test
    void outgoingCallsAreComputedInTheDocumentTheItemWasPreparedIn() throws Exception {
        var item = callHierarchyItem();
        var call = new CallHierarchyOutgoingCall(callHierarchyItem(), List.of());
        when(language.get(CallHierarchyService.class)).thenReturn(callHierarchyService);
        readsDocument();
        when(callHierarchyService.outgoingCalls(resource, item)).thenReturn(List.of(call));

        var calls = server.callHierarchyOutgoingCalls(new CallHierarchyOutgoingCallsParams(item))
                .get(10, TimeUnit.SECONDS);

        assertThat(calls).containsExactly(call);
        verify(workspaceManager).doRead(eq(URI.createURI(DOCUMENT)), any());
    }

    private Injector createInjector() {
        var registry = new ResourceServiceProviderRegistryImpl();
        registry.getExtensionToFactoryMap().put("semantifyr", language);
        registry.getExtensionToFactoryMap().put("gamma", otherLanguage);
        return Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bind(ExecutorService.class).toInstance(executorService);
                bind(IRequestManager.class).to(LockingRequestManager.class);
                bind(IResourceServiceProvider.Registry.class).toInstance(registry);
                bind(WorkspaceManager.class).toProvider(() -> workspaceManager);
                bind(PortfolioProvider.class).toInstance(portfolioProvider);
                bind(CompletionTriggerCharacters.class)
                        .toInstance(CompletionTriggerCharacters.NAVIGATION_AND_QUALIFIER);
            }
        });
    }

    private static VerificationPortfolio probedPortfolio() {
        var portfolio = mock(VerificationPortfolio.class);
        when(portfolio.getId()).thenReturn("probed");
        when(portfolio.getDisplayName()).thenReturn("Probed");
        when(portfolio.getDescription()).thenReturn("A portfolio whose probe the test holds.");
        return portfolio;
    }

    private static JsonElement timeoutSettings() {
        return JsonParser.parseString("""
                {"semantifyr": {"timeoutSeconds": 42}}
                """);
    }

    private static TypeHierarchyItem typeHierarchyItem() {
        var range = new Range(new Position(0, 0), new Position(0, 1));
        var item = new TypeHierarchyItem("Lamp", SymbolKind.Class, LIBRARY, range, range);
        item.setData(preparedInTheDocument());
        return item;
    }

    private static CallHierarchyItem callHierarchyItem() {
        var range = new Range(new Position(0, 0), new Position(0, 1));
        var item = new CallHierarchyItem("main", SymbolKind.Method, LIBRARY, range, range);
        item.setData(preparedInTheDocument());
        return item;
    }

    private static JsonElement preparedInTheDocument() {
        return CommandGson.INSTANCE.toJsonTree(new HierarchyItemData(DOCUMENT, LIBRARY + "#/0"));
    }

    private void readsDocument() {
        when(workspaceManager.doRead(any(URI.class), any())).thenAnswer(invocation -> {
            Function2<Object, XtextResource, Object> work = invocation.getArgument(1);
            return work.apply(null, resource);
        });
    }
}
