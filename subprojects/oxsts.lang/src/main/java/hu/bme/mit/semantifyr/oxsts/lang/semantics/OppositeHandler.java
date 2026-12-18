/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import java.util.ArrayList;
import java.util.List;

public class OppositeHandler {

    @Inject
    private SubsetHandler subsetHandler;

    public FeatureDeclaration getOppositeFeature(FeatureDeclaration feature) {
        var opposites = getOppositeFeatures(feature);
        if (opposites.isEmpty()) {
            return null;
        }
        return opposites.getFirst();
    }

    public List<FeatureDeclaration> getOppositeFeatures(FeatureDeclaration feature) {
        var opposites = new ArrayList<FeatureDeclaration>();
        for (var held : subsetHandler.getSubsetChain(feature)) {
            var opposite = held.getOpposite();
            if (opposite != null && !opposite.eIsProxy() && !opposites.contains(opposite)) {
                opposites.add(opposite);
            }
        }
        return opposites;
    }
}
