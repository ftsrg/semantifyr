/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import java.util.Map;
import org.eclipse.emf.common.util.DiagnosticChain;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EObjectValidator;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.validation.CompositeEValidator;

public class OxstsCompositeEValidator extends CompositeEValidator {

    @Override
    protected void initDefaults() {
        if (!isUseEObjectValidator()) {
            return;
        }
        addValidator(new EObjectValidator() {
            // the linker reports an unresolved reference with a nicer message
            @Override
            public boolean validate_EveryProxyResolves(
                    EObject eObject, DiagnosticChain diagnostics, Map<Object, Object> context) {
                return true;
            }

            @Override
            public boolean validate_NoCircularContainment(
                    EObject eObject, DiagnosticChain diagnostics, Map<Object, Object> context) {
                return true;
            }

            // a feature that a syntax error left unset carries that error
            @Override
            public boolean validate_EveryMultiplicityConforms(
                    EObject eObject, DiagnosticChain diagnostics, Map<Object, Object> context) {
                if (eObject.eResource() instanceof XtextResource resource
                        && resource.getParseResult() != null
                        && resource.getParseResult().hasSyntaxErrors()) {
                    return true;
                }
                return super.validate_EveryMultiplicityConforms(eObject, diagnostics, context);
            }
        });
    }
}
