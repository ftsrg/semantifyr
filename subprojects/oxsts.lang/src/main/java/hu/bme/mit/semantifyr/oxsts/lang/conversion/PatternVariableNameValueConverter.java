/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.conversion;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.resource.OxstsDerivedStateComputer;
import org.eclipse.xtext.conversion.IValueConverter;
import org.eclipse.xtext.conversion.ValueConverterException;
import org.eclipse.xtext.nodemodel.INode;

public class PatternVariableNameValueConverter implements IValueConverter<String> {

    @Inject
    private IdentifierValueConverter identifierValueConverter;

    @Override
    public String toValue(String string, INode node) throws ValueConverterException {
        return identifierValueConverter.toValue(string, node);
    }

    @Override
    public String toString(String value) throws ValueConverterException {
        if (OxstsDerivedStateComputer.SELF_VARIABLE_NAME.equals(identifierValueConverter.toValue(value, null))) {
            return OxstsDerivedStateComputer.SELF_VARIABLE_NAME;
        }
        return identifierValueConverter.toString(value);
    }
}
