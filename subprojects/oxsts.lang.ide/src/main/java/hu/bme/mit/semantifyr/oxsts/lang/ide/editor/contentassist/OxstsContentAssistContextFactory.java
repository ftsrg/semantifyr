/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.editor.contentassist;

import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.eclipse.xtext.Keyword;
import org.eclipse.xtext.ide.editor.contentassist.ContentAssistContext;
import org.eclipse.xtext.ide.editor.contentassist.antlr.ContentAssistContextFactory;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.util.ITextRegion;
import org.eclipse.xtext.util.TextRegion;

// A bare `Name::`, or the `Name:` typed towards it, parses as a name and an error token, so its contexts are computed
// as if the cursor stood before Name.
public class OxstsContentAssistContextFactory extends ContentAssistContextFactory {

    private static final Pattern BARE_QUALIFIER = Pattern.compile("(?<![\\w'])(?:(?:%1$s|%2$s)::)*(?:%1$s|%2$s)::?$"
            .formatted(NamingUtil.ID_REGEX_STRING, NamingUtil.QUOTED_ID_REGEX_STRING));

    private String document;

    @Override
    public ContentAssistContext[] create(String document, ITextRegion selection, int offset, XtextResource resource) {
        this.document = document;
        return super.create(document, selection, offset, resource);
    }

    @Override
    protected ContentAssistContext[] doCreateContexts(int offset) {
        var start = bareQualifierStartOrNegative(offset);
        if (start < 0) {
            return super.doCreateContexts(offset);
        }
        var prefix = document.substring(start, offset);
        return Arrays.stream(super.doCreateContexts(start))
                .filter(context -> {
                    return context.getPrefix().isEmpty();
                })
                .map(context -> {
                    return context.copy()
                            .setPrefix(prefix)
                            .setOffset(offset)
                            .setReplaceRegion(new TextRegion(start, prefix.length()))
                            .toContext();
                })
                .toArray(ContentAssistContext[]::new);
    }

    private int bareQualifierStartOrNegative(int offset) {
        if (offset < 1 || document.charAt(offset - 1) != ':' || isGrammarColon(offset - 1)) {
            return -1;
        }
        var matcher = BARE_QUALIFIER.matcher(document);
        matcher.region(0, offset);
        matcher.useTransparentBounds(true);
        if (!matcher.find()) {
            return -1;
        }
        var start = matcher.start();
        var leaf = NodeModelUtils.findLeafNodeAtOffset(parseResult.getRootNode(), start);
        if (leaf == null || leaf.isHidden() || leaf.getOffset() != start) {
            return -1;
        }
        return start;
    }

    private boolean isGrammarColon(int offset) {
        var leaf = NodeModelUtils.findLeafNodeAtOffset(parseResult.getRootNode(), offset);
        return leaf != null
                && leaf.getOffset() == offset
                && leaf.getSyntaxErrorMessage() == null
                && leaf.getGrammarElement() instanceof Keyword keyword
                && ":".equals(keyword.getValue());
    }
}
