/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.contentassist.antlr;

import hu.bme.mit.semantifyr.oxsts.lang.ide.contentassist.antlr.internal.InternalOxstsParser;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;
import org.antlr.runtime.Token;
import org.antlr.runtime.TokenSource;

// the content assist lexer numbers its tokens as the parser's does
public class OxstsTokenSource extends hu.bme.mit.semantifyr.oxsts.lang.parser.antlr.OxstsTokenSource {

    public OxstsTokenSource(TokenSource delegate) {
        super(new ClosureBeingTyped(delegate));
    }

    // content assist reads the text up to the cursor, so `name+(` and `name+(name` at its end are a closure being typed
    private static final class ClosureBeingTyped implements TokenSource {

        private static final Pattern NAME =
                Pattern.compile(NamingUtil.ID_REGEX_STRING + "|" + NamingUtil.QUOTED_ID_REGEX_STRING);

        private final TokenSource delegate;

        private final Deque<Token> buffer = new ArrayDeque<>();

        private boolean seenName;

        private ClosureBeingTyped(TokenSource delegate) {
            this.delegate = delegate;
        }

        @Override
        public Token nextToken() {
            var fromStream = buffer.isEmpty();
            var token = fromStream ? delegate.nextToken() : buffer.removeFirst();
            if (seenName
                    && fromStream
                    && token.getType() == InternalOxstsParser.PlusSign
                    && isFollowedByArgumentsBeingTyped()) {
                token.setType(InternalOxstsParser.RULE_TRANSITIVE_CLOSURE);
            }
            if (!isHidden(token)) {
                seenName = isName(token);
            }
            return token;
        }

        @Override
        public String getSourceName() {
            return delegate.getSourceName();
        }

        private boolean isFollowedByArgumentsBeingTyped() {
            if (bufferNextVisible().getType() != InternalOxstsParser.LeftParenthesis) {
                return false;
            }
            var next = bufferNextVisible();
            return next.getType() == Token.EOF
                    || isName(next) && bufferNextVisible().getType() == Token.EOF;
        }

        private Token bufferNextVisible() {
            Token token;
            do {
                token = delegate.nextToken();
                buffer.addLast(token);
            } while (token.getType() != Token.EOF && isHidden(token));
            return token;
        }

        private static boolean isHidden(Token token) {
            var type = token.getType();
            return type == InternalOxstsParser.RULE_WS
                    || type == InternalOxstsParser.RULE_SL_COMMENT
                    || type == InternalOxstsParser.RULE_ML_COMMENT;
        }

        private static boolean isName(Token token) {
            return token.getType() != Token.EOF
                    && token.getText() != null
                    && NAME.matcher(token.getText()).matches();
        }
    }
}
