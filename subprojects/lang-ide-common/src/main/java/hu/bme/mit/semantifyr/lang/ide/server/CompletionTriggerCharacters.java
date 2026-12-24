/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

import java.util.List;

public record CompletionTriggerCharacters(List<String> characters) {

    public static final CompletionTriggerCharacters NAVIGATION = new CompletionTriggerCharacters(List.of("."));

    public static final CompletionTriggerCharacters NAVIGATION_AND_QUALIFIER =
            new CompletionTriggerCharacters(List.of(".", ":"));
}
