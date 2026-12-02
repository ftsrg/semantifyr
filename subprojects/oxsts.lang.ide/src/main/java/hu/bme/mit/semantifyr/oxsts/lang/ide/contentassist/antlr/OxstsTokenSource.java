/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.contentassist.antlr;

import org.antlr.runtime.TokenSource;

// the content assist lexer numbers its tokens as the parser's does
public class OxstsTokenSource extends hu.bme.mit.semantifyr.oxsts.lang.parser.antlr.OxstsTokenSource {

    public OxstsTokenSource(TokenSource delegate) {
        super(delegate);
    }
}
