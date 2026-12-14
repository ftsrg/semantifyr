/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.contentassist.antlr;

import hu.bme.mit.semantifyr.oxsts.lang.parser.antlr.internal.InternalOxstsParser;
import org.antlr.runtime.Token;
import org.antlr.runtime.TokenSource;

// the content assist lexer numbers its tokens as the parser's does
public class OxstsTokenSource extends hu.bme.mit.semantifyr.oxsts.lang.parser.antlr.OxstsTokenSource {

    public OxstsTokenSource(TokenSource delegate) {
        super(delegate);
    }

    // content assist reads the text up to the cursor, so `(` or `(name` at its end may open a closure's arguments
    @Override
    protected boolean isFollowedByClosureArguments() {
        if (bufferNextVisible().getType() != InternalOxstsParser.LeftParenthesis) {
            return false;
        }
        var next = bufferNextVisible();
        if (next.getType() == Token.EOF) {
            return true;
        }
        if (!isName(next)) {
            return false;
        }
        var type = bufferNextVisible().getType();
        return type == InternalOxstsParser.Comma || type == Token.EOF;
    }
}
