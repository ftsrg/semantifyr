/*
 * SPDX-FileCopyrightText: 2021-2024 The Refinery Authors <https://refinery.tools/>
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.parser.antlr;

import hu.bme.mit.semantifyr.oxsts.lang.parser.antlr.internal.InternalOxstsParser;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;
import org.antlr.runtime.Token;
import org.antlr.runtime.TokenSource;

// adapted from Refinery's ProblemTokenSource: a `+` after a name, followed by `(`, a name and a comma, is a closure
public class OxstsTokenSource implements TokenSource {

    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*|'[^'\r\n]*'");

    private final TokenSource delegate;

    private final Deque<Token> buffer = new ArrayDeque<>();

    private boolean seenName;

    public OxstsTokenSource(TokenSource delegate) {
        this.delegate = delegate;
    }

    @Override
    public Token nextToken() {
        var fromStream = buffer.isEmpty();
        var token = fromStream ? delegate.nextToken() : buffer.removeFirst();
        if (seenName && fromStream && hasText(token, "+") && isFollowedByClosureArguments()) {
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

    private boolean isFollowedByClosureArguments() {
        return hasText(peekVisible(), "(") && isName(peekVisible()) && hasText(peekVisible(), ",");
    }

    private Token peekVisible() {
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

    private static boolean hasText(Token token, String text) {
        return text.equals(token.getText());
    }

    private static boolean isName(Token token) {
        return token.getType() != Token.EOF
                && token.getText() != null
                && NAME.matcher(token.getText()).matches();
    }
}
