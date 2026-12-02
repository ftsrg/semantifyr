/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.imports.PackageLevelNames;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DataTypeDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParametricDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.linking.impl.LinkingHelper;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.nodemodel.INode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.util.Strings;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class NameValidator extends ComposedOxstsValidator {

    @Inject
    private PackageLevelNames packageLevelNames;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private LinkingHelper linkingHelper;

    @Inject
    private IQualifiedNameConverter qualifiedNameConverter;

    @Inject
    private IQualifiedNameProvider qualifiedNameProvider;

    @Check
    public void checkUniqueDeclarations(OxstsModelPackage oxstsPackage) {
        checkUniqueSimpleNames(oxstsPackage.getDeclarations());
    }

    @Check
    public void checkUniqueEnumLiterals(EnumDeclaration enumDeclaration) {
        checkUniqueSimpleNames(enumDeclaration.getLiterals());
    }

    @Check
    public void checkUniqueMembers(RecordDeclaration recordDeclaration) {
        checkUniqueSimpleNames(recordDeclaration.getMembers());
    }

    @Check
    public void checkUniqueMembers(ClassDeclaration classDeclaration) {
        checkUniqueSimpleNames(classDeclaration.getMembers());
    }

    @Check
    public void checkUniqueMembers(FeatureDeclaration featureDeclaration) {
        checkUniqueSimpleNames(featureDeclaration.getInnerFeatures());
    }

    @Check
    public void checkUniqueParameters(ParametricDeclaration parametricDeclaration) {
        checkUniqueSimpleNames(parametricDeclaration.getParameters());
    }

    // a reference resolves to the first of two locals of one sequence
    @Check
    public void checkUniqueLocalVariables(SequenceOperation sequenceOperation) {
        checkUniqueSimpleNames(sequenceOperation.getSteps().stream()
                .filter(LocalVarDeclarationOperation.class::isInstance)
                .map(LocalVarDeclarationOperation.class::cast)
                .toList());
    }

    @Check
    public void checkDataTypeOnlyInBuiltin(DataTypeDeclaration dataTypeDeclaration) {
        if (!builtinSymbolResolver.isBuiltin(dataTypeDeclaration)) {
            acceptError(
                    "Custom data types are not allowed!",
                    dataTypeDeclaration,
                    OxstsIssueCodes.DATA_TYPE_NOT_IN_BUILTIN_ISSUE);
        }
    }

    @Check
    public void checkAmbiguousReference(EObject element) {
        if (!(EcoreUtil2.getRootContainer(element) instanceof OxstsModelPackage modelPackage)) {
            return;
        }
        for (var reference : element.eClass().getEAllReferences()) {
            if (reference.isContainment() || reference.isContainer() || reference.isDerived()) {
                continue;
            }
            checkAmbiguousTargets(element, modelPackage, reference);
        }
    }

    private void checkAmbiguousTargets(EObject element, OxstsModelPackage modelPackage, EReference reference) {
        var value = element.eGet(reference, false);
        List<?> values;
        if (reference.isMany()) {
            values = (List<?>) value;
        } else {
            values = Collections.singletonList(value);
        }
        List<INode> nodes = null;
        for (var index = 0; index < values.size(); index++) {
            if (!(values.get(index) instanceof EObject target)
                    || target.eIsProxy()
                    || !(target.eContainer() instanceof OxstsModelPackage || target instanceof EnumLiteral)) {
                continue;
            }
            if (nodes == null) {
                nodes = NodeModelUtils.findNodesForFeature(element, reference);
            }
            if (index >= nodes.size()) {
                break;
            }
            var text = linkingHelper.getCrossRefNodeAsString(nodes.get(index), true);
            if (Strings.isEmpty(text)) {
                continue;
            }
            reportAmbiguousTarget(element, modelPackage, reference, index, target, text);
        }
    }

    private void reportAmbiguousTarget(
            EObject element,
            OxstsModelPackage modelPackage,
            EReference reference,
            int index,
            EObject target,
            String text) {
        var candidates =
                packageLevelNames.candidates(modelPackage, reference, qualifiedNameConverter.toQualifiedName(text));
        if (candidates.size() < 2 || !candidates.contains(qualifiedNameProvider.getFullyQualifiedName(target))) {
            return;
        }
        var qualifiedNames =
                candidates.stream().map(qualifiedNameConverter::toString).toList();
        var message = "Ambiguous reference '%s': it names both %s; write the qualified name %s."
                .formatted(text, String.join(" and ", qualifiedNames), String.join(" or ", qualifiedNames));
        int issueIndex;
        if (reference.isMany()) {
            issueIndex = index;
        } else {
            issueIndex = INSIGNIFICANT_INDEX;
        }
        acceptError(message, element, reference, issueIndex, OxstsIssueCodes.AMBIGUOUS_REFERENCE);
    }

    @Check
    public void checkDeclaredInAnotherFileOfThePackage(OxstsModelPackage modelPackage) {
        if (Strings.isEmpty(modelPackage.getName())) {
            return;
        }
        for (var declaration : modelPackage.getDeclarations()) {
            var other = packageLevelNames.earlierDeclaringResource(declaration);
            if (other == null) {
                continue;
            }
            var message = "'%s' is also declared in %s, which other files of the package resolve it to."
                    .formatted(
                            qualifiedNameConverter.toString(qualifiedNameProvider.getFullyQualifiedName(declaration)),
                            other.getURI().lastSegment());
            acceptWarning(
                    message,
                    declaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    INSIGNIFICANT_INDEX,
                    OxstsIssueCodes.DECLARED_IN_ANOTHER_FILE);
        }
    }

    private void checkUniqueSimpleNames(Iterable<? extends NamedElement> namedElements) {
        var names = new LinkedHashMap<String, Set<NamedElement>>();
        for (var namedElement : namedElements) {
            names.computeIfAbsent(NamingUtil.getName(namedElement), ignored -> {
                        return new LinkedHashSet<>();
                    })
                    .add(namedElement);
        }
        for (var entry : names.entrySet()) {
            var elementsWithName = entry.getValue();
            if (elementsWithName.size() <= 1) {
                continue;
            }
            var message = "Duplicate name '%s'.".formatted(entry.getKey());
            for (var namedElement : elementsWithName) {
                acceptError(
                        message,
                        namedElement,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        0,
                        OxstsIssueCodes.DUPLICATE_NAME_ISSUE);
            }
        }
    }
}
