/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.editor.contentassist;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.services.OxstsGrammarAccess;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DataTypeDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParametricDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.CrossReference;
import org.eclipse.xtext.ide.editor.contentassist.ContentAssistContext;
import org.eclipse.xtext.ide.editor.contentassist.ContentAssistEntry;
import org.eclipse.xtext.ide.editor.contentassist.IdeCrossrefProposalProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.IEObjectDescription;
import org.eclipse.xtext.util.TextRegion;

public class OxstsIdeCrossrefProposalProvider extends IdeCrossrefProposalProvider {

    public static final String KIND_ENUM_MEMBER = "ENUM_MEMBER";

    public static final String KIND_STRUCT = "STRUCT";

    @Inject
    private OxstsGrammarAccess grammarAccess;

    @Override
    protected ContentAssistEntry createProposal(
            IEObjectDescription candidate, CrossReference crossReference, ContentAssistContext context) {
        var entry = super.createProposal(candidate, crossReference, context);
        if (entry == null) {
            return null;
        }
        var element = candidate.getEObjectOrProxy();
        entry.setKind(kind(element));
        if (element.eIsProxy()) {
            entry.setDescription(packageName(candidate.getQualifiedName()));
            return entry;
        }
        entry.setDescription(detail(element, candidate));
        if (isFollowedByArguments(context)) {
            return entry;
        }
        if (element instanceof ParametricDeclaration callable && OxstsUtils.isCallable(callable)) {
            addCallArguments(entry, callable, context);
        } else if (crossReference == grammarAccess.getPatternAtomAccess().getSymbolNamedElementCrossReference_0_0_1_0()
                && (element instanceof FeatureDeclaration || element instanceof ClassDeclaration)) {
            addEmptyArguments(entry, context);
        }
        return entry;
    }

    private String detail(EObject element, IEObjectDescription candidate) {
        if (element instanceof EnumLiteral literal) {
            return NamingUtil.getName(literal.eContainer());
        }
        var detail = DeclarationSignatures.detail(element);
        if (detail != null) {
            return detail;
        }
        return packageName(candidate.getQualifiedName());
    }

    private String packageName(QualifiedName qualifiedName) {
        if (qualifiedName == null || qualifiedName.getSegmentCount() < 2) {
            return null;
        }
        return getQualifiedNameConverter().toString(qualifiedName.skipLast(1));
    }

    private void addCallArguments(
            ContentAssistEntry entry, ParametricDeclaration callable, ContentAssistContext context) {
        var start = context.getOffset() - entry.getPrefix().length();
        var proposal = new StringBuilder(entry.getProposal()).append("(");
        var parameters = callable.getParameters();
        for (var index = 0; index < parameters.size(); index++) {
            if (index > 0) {
                proposal.append(", ");
            }
            var name = parameters.get(index).getName();
            entry.getEditPositions().add(new TextRegion(start + proposal.length(), name.length()));
            proposal.append(name);
        }
        proposal.append(")");
        entry.setLabel(entry.getProposal());
        entry.setProposal(proposal.toString());
        entry.setEscapePosition(start + proposal.length());
    }

    private void addEmptyArguments(ContentAssistEntry entry, ContentAssistContext context) {
        var start = context.getOffset() - entry.getPrefix().length();
        entry.setLabel(entry.getProposal());
        entry.setProposal(entry.getProposal() + "()");
        entry.setEscapePosition(start + entry.getProposal().length() - 1);
    }

    private boolean isFollowedByArguments(ContentAssistContext context) {
        var text = context.getRootNode().getText();
        var index = context.getOffset();
        while (index < text.length() && Character.isJavaIdentifierPart(text.charAt(index))) {
            index++;
        }
        return index < text.length() && text.charAt(index) == '(';
    }

    private String kind(EObject element) {
        return switch (element) {
            case ClassDeclaration _ -> ContentAssistEntry.KIND_CLASS;
            case DataTypeDeclaration _ -> ContentAssistEntry.KIND_CLASS;
            case EnumDeclaration _ -> ContentAssistEntry.KIND_ENUM;
            case RecordDeclaration _ -> KIND_STRUCT;
            case AnnotationDeclaration _ -> ContentAssistEntry.KIND_INTERFACE;
            case OxstsModelPackage _ -> ContentAssistEntry.KIND_MODULE;
            case EnumLiteral _ -> KIND_ENUM_MEMBER;
            case TransitionDeclaration _ -> ContentAssistEntry.KIND_METHOD;
            case PropertyDeclaration _ -> ContentAssistEntry.KIND_FUNCTION;
            case PatternDeclaration _ -> ContentAssistEntry.KIND_FUNCTION;
            case FeatureDeclaration _ -> ContentAssistEntry.KIND_PROPERTY;
            case ParameterDeclaration _ -> ContentAssistEntry.KIND_VARIABLE;
            case VariableDeclaration variable
            when variable.eContainer() instanceof ClassDeclaration
                    || variable.eContainer() instanceof RecordDeclaration -> ContentAssistEntry.KIND_FIELD;
            case VariableDeclaration _ -> ContentAssistEntry.KIND_VARIABLE;
            default -> ContentAssistEntry.KIND_REFERENCE;
        };
    }
}
