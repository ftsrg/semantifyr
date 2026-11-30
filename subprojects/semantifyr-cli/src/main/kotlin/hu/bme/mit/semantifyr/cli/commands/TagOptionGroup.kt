/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import hu.bme.mit.semantifyr.verifier.discovery.CaseFilter

class TagOptionGroup : OptionGroup("Case tags") {
    private val includeTags by option("--include-tag")
        .multiple()
        .help("Select the cases with this tag, repeatable.")

    private val excludeTags by option("--exclude-tag")
        .multiple()
        .help("Skip the cases with this tag, repeatable.")

    val filter by lazy {
        CaseFilter.Tags(including = includeTags.toSet(), excluding = excludeTags.toSet())
    }
}
