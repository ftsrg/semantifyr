/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class FeatureValidator extends ComposedOxstsValidator {

    @Inject
    private OppositeHandler oppositeHandler;

    @Check
    public void checkOpposite(FeatureDeclaration featureDeclaration) {
        var opposite = featureDeclaration.getOpposite();
        if (opposite == null) {
            if (featureDeclaration.getKind() == FeatureKind.CONTAINER) {
                acceptError(
                        "Container feature must have an opposite.",
                        featureDeclaration,
                        OxstsIssueCodes.INCORRECT_OPPOSITE);
            }
            return;
        }
        var oppositeOpposite = opposite.getOpposite();
        if (oppositeOpposite == null) {
            acceptError(
                    "Expected feature to have opposite '%s'.".formatted(NamingUtil.getName(featureDeclaration)),
                    opposite,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        } else if (oppositeOpposite != featureDeclaration) {
            acceptError(
                    "Expected feature to have opposite '%s', got '%s' instead."
                            .formatted(NamingUtil.getName(featureDeclaration), NamingUtil.getName(oppositeOpposite)),
                    opposite,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        } else if (featureDeclaration.getKind() == FeatureKind.CONTAINER
                && opposite.getKind() != FeatureKind.CONTAINMENT) {
            acceptError(
                    "Container's opposite must be containment.",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        } else if (featureDeclaration.getKind() == FeatureKind.CONTAINMENT
                && opposite.getKind() != FeatureKind.CONTAINER) {
            acceptError(
                    "Containment's opposite must be container.",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        }
    }

    @Check
    public void checkDerivedFeatureHasOpposite(FeatureDeclaration featureDeclaration) {
        if (featureDeclaration.getKind() == FeatureKind.DERIVED
                && featureDeclaration.getOpposite() == null
                && oppositeHandler.getOppositeFeature(featureDeclaration) == null) {
            acceptError(
                    "A `derived refers` is computed from its opposite, and '"
                            + featureDeclaration.getName()
                            + "' has none; other derivations are not yet supported by the compiler.",
                    featureDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkSubsetsTarget(FeatureDeclaration featureDeclaration) {
        var superset = featureDeclaration.getSuperset();
        if (superset == null || superset.eIsProxy()) {
            return;
        }
        String reason;
        if (superset.getKind() == FeatureKind.DERIVED) {
            reason = "a `derived refers` holds the instances its opposite gives it";
        } else if (superset.getExpression() != null) {
            reason = "a bound feature holds the instances its expression gives it";
        } else {
            return;
        }
        acceptError(
                "'"
                        + featureDeclaration.getName()
                        + "' cannot subset '"
                        + superset.getName()
                        + "': "
                        + reason
                        + ", so the instances of '"
                        + featureDeclaration.getName()
                        + "' would not reach it.",
                featureDeclaration,
                OxstsPackage.Literals.FEATURE_DECLARATION__SUPERSET,
                0,
                OxstsIssueCodes.INCORRECT_SUBSETS);
    }
}
