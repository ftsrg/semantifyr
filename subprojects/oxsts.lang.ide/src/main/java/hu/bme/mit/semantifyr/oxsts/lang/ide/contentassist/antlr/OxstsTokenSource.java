/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.contentassist.antlr;

import hu.bme.mit.semantifyr.oxsts.lang.ide.contentassist.antlr.internal.InternalOxstsParser;
import hu.bme.mit.semantifyr.oxsts.lang.parser.antlr.TransitiveClosureTokenSource;
import org.antlr.runtime.Token;
import org.antlr.runtime.TokenSource;

public class OxstsTokenSource extends TransitiveClosureTokenSource {

    public OxstsTokenSource(TokenSource delegate) {
        super(delegate);
    }

    @Override
    protected int getTransitiveClosureType() {
        return InternalOxstsParser.RULE_TRANSITIVE_CLOSURE;
    }

    @Override
    protected boolean isHidden(Token token) {
        var type = token.getType();
        return type == InternalOxstsParser.RULE_WS
                || type == InternalOxstsParser.RULE_SL_COMMENT
                || type == InternalOxstsParser.RULE_ML_COMMENT;
    }
}
