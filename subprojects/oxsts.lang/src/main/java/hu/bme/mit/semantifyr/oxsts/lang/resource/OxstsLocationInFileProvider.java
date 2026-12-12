/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.resource;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.resource.DefaultLocationInFileProvider;
import org.eclipse.xtext.util.ITextRegion;

public class OxstsLocationInFileProvider extends DefaultLocationInFileProvider {

    @Override
    protected ITextRegion doGetTextRegion(EObject object, RegionDescription query) {
        if (object instanceof PatternVariable variable) {
            var occurrence = firstOccurrenceOrNull(variable);
            if (occurrence == null) {
                return ITextRegion.EMPTY_REGION;
            }
            return super.doGetTextRegion(occurrence, query);
        }
        return super.doGetTextRegion(object, query);
    }

    private static PatternVariableReference firstOccurrenceOrNull(PatternVariable variable) {
        if (variable.eContainer() instanceof PatternVariableReference singleton) {
            return singleton;
        }
        if (variable.eContainer() == null) {
            return null;
        }
        for (var reference : EcoreUtil2.eAllOfType(variable.eContainer(), PatternVariableReference.class)) {
            if (reference.getVariable() == variable) {
                return reference;
            }
        }
        return null;
    }
}
