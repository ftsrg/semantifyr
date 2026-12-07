/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang;

import com.google.inject.Binder;
import com.google.inject.name.Names;
import hu.bme.mit.semantifyr.frontends.gamma.lang.conversion.GammaValueConverterService;
import hu.bme.mit.semantifyr.frontends.gamma.lang.naming.GammaQualifiedNameConverter;
import hu.bme.mit.semantifyr.frontends.gamma.lang.scoping.EmptyGlobalScopeProvider;
import hu.bme.mit.semantifyr.frontends.gamma.lang.scoping.GammaLocalScopeProvider;
import hu.bme.mit.semantifyr.frontends.gamma.lang.serializer.SerializerAnalysesPrebuilder;
import org.eclipse.xtext.conversion.IValueConverterService;
import org.eclipse.xtext.formatting2.FormatterPreferenceKeys;
import org.eclipse.xtext.formatting2.FormatterRequest;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.preferences.MapBasedPreferenceValues;
import org.eclipse.xtext.scoping.IGlobalScopeProvider;
import org.eclipse.xtext.scoping.IScopeProvider;
import org.eclipse.xtext.scoping.impl.AbstractDeclarativeScopeProvider;

public class GammaRuntimeModule extends AbstractGammaRuntimeModule {

    @Override
    public Class<? extends IGlobalScopeProvider> bindIGlobalScopeProvider() {
        return EmptyGlobalScopeProvider.class;
    }

    @Override
    public Class<? extends IValueConverterService> bindIValueConverterService() {
        return GammaValueConverterService.class;
    }

    public Class<? extends IQualifiedNameConverter> bindIQualifiedNameConverter() {
        return GammaQualifiedNameConverter.class;
    }

    @Override
    public void configureIScopeProviderDelegate(Binder binder) {
        binder.bind(IScopeProvider.class)
                .annotatedWith(Names.named(AbstractDeclarativeScopeProvider.NAMED_DELEGATE))
                .to(GammaLocalScopeProvider.class);
    }

    @SuppressWarnings("unused")
    public void configureSerializerAnalysesPrebuilder(Binder binder) {
        binder.bind(SerializerAnalysesPrebuilder.class).asEagerSingleton();
    }

    @SuppressWarnings("unused")
    public void configureFormatterRequest(Binder binder) {
        binder.bind(FormatterRequest.class).toProvider(() -> {
            MapBasedPreferenceValues preferences = new MapBasedPreferenceValues();
            preferences.put(FormatterPreferenceKeys.lineSeparator, "\n");
            preferences.put(FormatterPreferenceKeys.indentation, "    ");
            return new FormatterRequest().setPreferences(preferences);
        });
    }
}
