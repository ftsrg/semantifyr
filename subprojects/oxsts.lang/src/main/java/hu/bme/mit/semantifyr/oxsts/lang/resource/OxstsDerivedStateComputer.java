/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.resource;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternQuantifier;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.conversion.ValueConverterException;
import org.eclipse.xtext.linking.impl.LinkingHelper;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.resource.DerivedStateAwareResource;
import org.eclipse.xtext.resource.IDerivedStateComputer;

public class OxstsDerivedStateComputer implements IDerivedStateComputer {

    public static final String SINGLETON_VARIABLE_NAME = "_";

    public static final String SELF_VARIABLE_NAME = "self";

    @Inject
    private LinkingHelper linkingHelper;

    @Inject
    private IQualifiedNameConverter qualifiedNameConverter;

    @Override
    public void installDerivedState(DerivedStateAwareResource resource, boolean preIndexingPhase) {
        for (var definition : patternDefinitionsOf(resource)) {
            if (OxstsUtils.isClassMember(definition)) {
                definition.setSelfVariable(createVariable(SELF_VARIABLE_NAME));
            }
            var known = new HashSet<String>();
            for (var parameter : OxstsUtils.getPatternParameters(definition)) {
                known.add(parameter.getName());
            }
            for (var body : definition.getBodies()) {
                createVariables(body, known);
            }
        }
    }

    @Override
    public void discardDerivedState(DerivedStateAwareResource resource) {
        for (var definition : patternDefinitionsOf(resource)) {
            definition.setSelfVariable(null);
            for (var quantifier : EcoreUtil2.eAllOfType(definition, PatternQuantifier.class)) {
                quantifier.getImplicitVariables().clear();
            }
            for (var reference : EcoreUtil2.eAllOfType(definition, PatternVariableReference.class)) {
                reference.setSingletonVariable(null);
            }
        }
    }

    private static List<PatternDefinition> patternDefinitionsOf(DerivedStateAwareResource resource) {
        var definitions = new ArrayList<PatternDefinition>();
        for (var root : resource.getContents()) {
            if (root instanceof OxstsModelPackage) {
                for (var definition : EcoreUtil2.eAllOfType(root, PatternDefinition.class)) {
                    // a copy carries the variables of its original and no text to derive them from
                    if (OxstsUtils.isDefinedByPattern(definition) && NodeModelUtils.getNode(definition) != null) {
                        definitions.add(definition);
                    }
                }
            }
        }
        return definitions;
    }

    private void createVariables(PatternQuantifier quantifier, Set<String> inherited) {
        var known = new HashSet<>(inherited);
        var references = new ArrayList<PatternVariableReference>();
        var nested = new ArrayList<PatternQuantifier>();
        var contents = quantifier.eAllContents();
        while (contents.hasNext()) {
            var next = contents.next();
            if (next instanceof PatternQuantifier nestedQuantifier && opensQuantifier(nestedQuantifier)) {
                nested.add(nestedQuantifier);
                contents.prune();
            } else if (next instanceof PatternVariableReference reference) {
                references.add(reference);
            }
        }
        for (var reference : references) {
            var name = nameOrNull(reference);
            if (SINGLETON_VARIABLE_NAME.equals(name)) {
                reference.setSingletonVariable(createVariable(name));
            } else if (name != null && known.add(name)) {
                quantifier.getImplicitVariables().add(createVariable(name));
            }
        }
        for (var nestedQuantifier : nested) {
            createVariables(nestedQuantifier, known);
        }
    }

    private static boolean opensQuantifier(EObject object) {
        return switch (object) {
            case PatternAggregation _ -> true;
            case PatternAtom atom -> atom.isNegated();
            case PatternComparison comparison ->
                comparison.getOp() == ComparisonOp.EQ && OxstsUtils.absenceTestedAtomOrNull(comparison) != null;
            default -> false;
        };
    }

    private String nameOrNull(PatternVariableReference reference) {
        var nodes = NodeModelUtils.findNodesForFeature(
                reference, OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE);
        if (nodes.isEmpty()) {
            return null;
        }
        try {
            var text = linkingHelper.getCrossRefNodeAsString(nodes.getFirst(), true);
            if (text == null || text.isEmpty()) {
                return null;
            }
            var qualifiedName = qualifiedNameConverter.toQualifiedName(text);
            if (qualifiedName.getSegmentCount() != 1) {
                return null;
            }
            return qualifiedName.getFirstSegment();
        } catch (ValueConverterException | IllegalArgumentException e) {
            return null;
        }
    }

    private static PatternVariable createVariable(String name) {
        var variable = OxstsFactory.eINSTANCE.createPatternVariable();
        variable.setName(name);
        return variable;
    }
}
