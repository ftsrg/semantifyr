/*
 * SPDX-FileCopyrightText: 2023-2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang;

import com.google.inject.Binder;
import com.google.inject.name.Names;
import hu.bme.mit.semantifyr.oxsts.lang.conversion.IDValueConverter;
import hu.bme.mit.semantifyr.oxsts.lang.conversion.OxstsValueConverterService;
import hu.bme.mit.semantifyr.oxsts.lang.library.OxstsLibraryProvider;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinOxstsLibraryProvider;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameConverter;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider;
import hu.bme.mit.semantifyr.oxsts.lang.resource.OxstsDerivedStateComputer;
import hu.bme.mit.semantifyr.oxsts.lang.resource.OxstsLocationInFileProvider;
import hu.bme.mit.semantifyr.oxsts.lang.resource.OxstsResourceDescriptionManager;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.OxstsGlobalScopeProvider;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.OxstsLocalScopeProvider;
import hu.bme.mit.semantifyr.xtext.common.SerializerAnalysesPrebuilder;
import org.eclipse.xtext.conversion.IValueConverterService;
import org.eclipse.xtext.conversion.impl.AbstractIDValueConverter;
import org.eclipse.xtext.formatting2.FormatterPreferenceKeys;
import org.eclipse.xtext.formatting2.FormatterRequest;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.preferences.MapBasedPreferenceValues;
import org.eclipse.xtext.resource.DerivedStateAwareResource;
import org.eclipse.xtext.resource.IDerivedStateComputer;
import org.eclipse.xtext.resource.ILocationInFileProvider;
import org.eclipse.xtext.resource.IResourceDescription;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.scoping.IGlobalScopeProvider;
import org.eclipse.xtext.scoping.IScopeProvider;
import org.eclipse.xtext.scoping.impl.AbstractDeclarativeScopeProvider;
import org.eclipse.xtext.util.ExceptionAcceptor;
import org.eclipse.xtext.validation.CompositeEValidator;

public class OxstsRuntimeModule extends AbstractOxstsRuntimeModule {

    @SuppressWarnings("unused")
    public Class<? extends IQualifiedNameConverter> bindIQualifiedNameConverter() {
        return OxstsQualifiedNameConverter.class;
    }

    @Override
    public Class<? extends IQualifiedNameProvider> bindIQualifiedNameProvider() {
        return OxstsQualifiedNameProvider.class;
    }

    @Override
    public Class<? extends IValueConverterService> bindIValueConverterService() {
        return OxstsValueConverterService.class;
    }

    @SuppressWarnings("unused")
    public Class<? extends AbstractIDValueConverter> bindAbstractIDValueConverter() {
        return IDValueConverter.class;
    }

    @SuppressWarnings("unused")
    public Class<? extends IResourceDescription.Manager> bindIResourceDescription$Manager() {
        return OxstsResourceDescriptionManager.class;
    }

    @Override
    public Class<? extends XtextResource> bindXtextResource() {
        return DerivedStateAwareResource.class;
    }

    @SuppressWarnings("unused")
    public Class<? extends IDerivedStateComputer> bindIDerivedStateComputer() {
        return OxstsDerivedStateComputer.class;
    }

    @Override
    public Class<? extends ILocationInFileProvider> bindILocationInFileProvider() {
        return OxstsLocationInFileProvider.class;
    }

    @Override
    public Class<? extends IGlobalScopeProvider> bindIGlobalScopeProvider() {
        return OxstsGlobalScopeProvider.class;
    }

    @SuppressWarnings("unused")
    public Class<? extends OxstsLibraryProvider> bindOxstsLibraryProvider() {
        return BuiltinOxstsLibraryProvider.class;
    }

    @Override
    public void configureIScopeProviderDelegate(Binder binder) {
        binder.bind(IScopeProvider.class)
                .annotatedWith(Names.named(AbstractDeclarativeScopeProvider.NAMED_DELEGATE))
                .to(OxstsLocalScopeProvider.class);
    }

    @SuppressWarnings("unused")
    public void configureUseEObjectValidator(Binder binder) {
        binder.bind(Boolean.class)
                .annotatedWith(Names.named(CompositeEValidator.USE_EOBJECT_VALIDATOR))
                .toInstance(false);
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
            return new FormatterRequest().setPreferences(preferences).setExceptionHandler(ExceptionAcceptor.THROWING);
        });
    }
}
