/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.editor;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import org.eclipse.xtext.EcoreUtil2;

public class PatternVariableTypes {

    @Inject
    private PatternClauseAnalyzer patternClauseAnalyzer;

    @Inject
    private PatternTypeResolver patternTypeResolver;

    public DomainDeclaration domainOrNull(PatternVariable variable) {
        var type = typeOrNull(variable);
        if (type == null || type.domain() == null || type.domain().eIsProxy()) {
            return null;
        }
        return type.domain();
    }

    private PatternType typeOrNull(PatternVariable variable) {
        if (OxstsUtils.isSelfVariable(variable)) {
            return patternTypeResolver.holderTypeOrNull((PatternDefinition) variable.eContainer());
        }
        var clause = EcoreUtil2.getContainerOfType(variable, Conjunction.class);
        if (!OxstsUtils.isImplicitVariable(variable) || clause == null) {
            return null;
        }
        return patternClauseAnalyzer.analyze(clause).types().get(variable);
    }
}
