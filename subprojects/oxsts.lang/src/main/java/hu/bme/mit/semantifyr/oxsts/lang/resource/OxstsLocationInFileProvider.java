/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.resource;

import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.resource.DefaultLocationInFileProvider;
import org.eclipse.xtext.util.ITextRegion;

public class OxstsLocationInFileProvider extends DefaultLocationInFileProvider {

    @Override
    protected ITextRegion doGetTextRegion(EObject object, RegionDescription query) {
        if (object instanceof PatternVariable variable) {
            var references = OxstsUtils.referencesTo(variable);
            if (references.isEmpty()) {
                return ITextRegion.EMPTY_REGION;
            }
            return super.doGetTextRegion(references.getFirst(), query);
        }
        return super.doGetTextRegion(object, query);
    }
}
