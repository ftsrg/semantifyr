/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

import com.google.inject.Singleton;
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.LockingRequestManager;
import java.util.concurrent.ExecutorService;
import org.eclipse.lsp4j.services.LanguageServer;
import org.eclipse.xtext.ide.ExecutorServiceProvider;
import org.eclipse.xtext.ide.server.DefaultProjectDescriptionFactory;
import org.eclipse.xtext.ide.server.IMultiRootWorkspaceConfigFactory;
import org.eclipse.xtext.ide.server.IProjectDescriptionFactory;
import org.eclipse.xtext.ide.server.LanguageServerImpl;
import org.eclipse.xtext.ide.server.MultiRootWorkspaceConfigFactory;
import org.eclipse.xtext.ide.server.ServerModule;
import org.eclipse.xtext.ide.server.WorkspaceManager;
import org.eclipse.xtext.ide.server.concurrent.IRequestManager;
import org.eclipse.xtext.resource.IContainer;
import org.eclipse.xtext.resource.IResourceServiceProvider;
import org.eclipse.xtext.resource.ResourceServiceProviderServiceLoader;
import org.eclipse.xtext.resource.containers.ProjectDescriptionBasedContainerManager;

public abstract class AbstractSemantifyrServerModule extends ServerModule {

    @Override
    protected void configure() {
        binder().bind(ExecutorService.class).toProvider(ExecutorServiceProvider.class);

        bind(LanguageServer.class).to(resolveLanguageServerClass());
        bind(LanguageServerImpl.class).to(resolveLanguageServerClass());
        bind(IResourceServiceProvider.Registry.class).toProvider(ResourceServiceProviderServiceLoader.class);
        bind(IMultiRootWorkspaceConfigFactory.class).to(MultiRootWorkspaceConfigFactory.class);
        bind(IProjectDescriptionFactory.class).to(DefaultProjectDescriptionFactory.class);
        bind(IContainer.Manager.class).to(ProjectDescriptionBasedContainerManager.class);
        bind(IRequestManager.class).to(LockingRequestManager.class);
        bind(CompletionTriggerCharacters.class).toInstance(completionTriggerCharacters());
        // the command handlers read the open documents of the language server's own workspace manager
        bind(WorkspaceManager.class)
                .to(DirectoryDeleteAwareWorkspaceManager.class)
                .in(Singleton.class);
    }

    protected Class<? extends LanguageServerImpl> resolveLanguageServerClass() {
        return ExtendedLanguageServer.class;
    }

    // the trigger characters are the server's, so a server module names those of the language it serves
    protected CompletionTriggerCharacters completionTriggerCharacters() {
        return CompletionTriggerCharacters.NAVIGATION;
    }
}
