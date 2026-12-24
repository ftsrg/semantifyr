/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server.symbol;

import com.google.inject.Singleton;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DataTypeDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.lsp4j.SymbolKind;
import org.eclipse.xtext.ide.server.symbol.DocumentSymbolMapper;

@Singleton
public class OxstsDocumentSymbolKindProvider extends DocumentSymbolMapper.DocumentSymbolKindProvider {

    @Override
    public SymbolKind getSymbolKind(EObject object) {
        return switch (object) {
            case OxstsModelPackage _ -> SymbolKind.Package;
            case ClassDeclaration _ -> SymbolKind.Class;
            case EnumDeclaration _ -> SymbolKind.Enum;
            case EnumLiteral _ -> SymbolKind.EnumMember;
            case RecordDeclaration _ -> SymbolKind.Struct;
            case DataTypeDeclaration _ -> SymbolKind.TypeParameter;
            case AnnotationDeclaration _ -> SymbolKind.Interface;
            case FeatureDeclaration _ -> SymbolKind.Property;
            case TransitionDeclaration _ -> SymbolKind.Method;
            case PropertyDeclaration _ -> SymbolKind.Function;
            case PatternDeclaration _ -> SymbolKind.Function;
            case VariableDeclaration variable -> getVariableKind(variable);
            case null, default -> null;
        };
    }

    private SymbolKind getVariableKind(VariableDeclaration variable) {
        return switch (variable.eContainer()) {
            case RecordDeclaration _ -> SymbolKind.Field;
            case ClassDeclaration _ -> SymbolKind.Variable;
            case InlinedOxsts _ -> SymbolKind.Variable;
            case null, default -> null;
        };
    }
}
