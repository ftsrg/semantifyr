/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.ide.editor.contentassist;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComponentDeclaration;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaUtils;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Region;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.State;
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StatechartDeclaration;
import hu.bme.mit.semantifyr.frontends.gamma.lang.services.GammaGrammarAccess;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.CrossReference;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.ide.editor.contentassist.ContentAssistContext;
import org.eclipse.xtext.ide.editor.contentassist.IIdeContentProposalAcceptor;
import org.eclipse.xtext.ide.editor.contentassist.IdeContentProposalProvider;
import org.eclipse.xtext.scoping.Scopes;

public class GammaIdeContentProposalProvider extends IdeContentProposalProvider {

    @Inject
    private GammaGrammarAccess grammarAccess;

    // the state atom being typed is not in the model yet, so its instance and region are read from the text
    @Override
    protected void _createProposals(
            CrossReference reference, ContentAssistContext context, IIdeContentProposalAcceptor acceptor) {
        var access = grammarAccess.getStateReferenceExpressionAccess();
        var completesRegion = reference == access.getRegionRegionCrossReference_1_0_0_2_0()
                || reference == access.getRegionRegionCrossReference_1_1_0_0();
        var completesState = reference == access.getStateStateCrossReference_1_0_0_4_0()
                || reference == access.getStateStateCrossReference_1_1_2_0();
        if (!completesRegion && !completesState) {
            super._createProposals(reference, context, acceptor);
            return;
        }
        var segments = typedSegments(context);
        List<? extends EObject> candidates = List.of();
        if (completesRegion && segments.size() <= 1) {
            candidates = regionsOf(componentAt(segments, context.getCurrentModel()));
        }
        if (completesState && !segments.isEmpty() && segments.size() <= 2) {
            var instancePath = segments.subList(0, segments.size() - 1);
            var regionName = segments.getLast();
            candidates = regionsOf(componentAt(instancePath, context.getCurrentModel())).stream()
                    .filter(it ->
                            regionName.size() == 1 && regionName.getFirst().equals(it.getName()))
                    .flatMap(it -> EcoreUtil2.typeSelect(it.getStateNodes(), State.class).stream())
                    .toList();
        }
        getCrossrefProposalProvider()
                .lookupCrossReference(
                        Scopes.scopeFor(candidates),
                        reference,
                        context,
                        acceptor,
                        getCrossrefFilter(reference, context));
    }

    private List<List<String>> typedSegments(ContentAssistContext context) {
        var segments = new ArrayList<List<String>>();
        var segment = new ArrayList<String>();
        var lastCompleteNode = context.getLastCompleteNode();
        for (var leaf : context.getRootNode().getLeafNodes()) {
            if (leaf.getTotalEndOffset() > lastCompleteNode.getTotalEndOffset()) {
                break;
            }
            if (leaf.isHidden()) {
                continue;
            }
            if (leaf.getGrammarElement()
                    == grammarAccess.getStateReferenceExpressionAccess().getStateKeyword_0()) {
                segments.clear();
                segment = new ArrayList<>();
            } else if (".".equals(leaf.getText())) {
                segments.add(segment);
                segment = new ArrayList<>();
            } else if (!"->".equals(leaf.getText())) {
                segment.add(leaf.getText());
            }
        }
        return segments;
    }

    private ComponentDeclaration componentAt(List<List<String>> instancePath, EObject model) {
        var component = GammaUtils.getTracedComponent(model);
        if (instancePath.isEmpty()) {
            return component;
        }
        for (var name : instancePath.getFirst()) {
            if (component == null) {
                return null;
            }
            var instance = GammaUtils.getInstances(component).stream()
                    .filter(it -> name.equals(it.getName()))
                    .findFirst();
            if (instance.isEmpty()
                    || instance.get().getComponent() == null
                    || instance.get().getComponent().eIsProxy()) {
                return null;
            }
            component = instance.get().getComponent();
        }
        return component;
    }

    private List<Region> regionsOf(ComponentDeclaration component) {
        if (component instanceof StatechartDeclaration statechart) {
            return GammaUtils.getAllRegions(statechart);
        }
        return List.of();
    }
}
