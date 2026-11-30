/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.google.inject.Inject
import hu.bme.mit.semantifyr.cli.common.options.VerificationCaseSpecificationOptionGroup
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.eclipse.xtext.resource.FileExtensionProvider

class ListCommand @Inject constructor(
    semantifyrLoader: SemantifyrLoader,
    fileExtensionProvider: FileExtensionProvider,
    verificationCaseDiscoverer: VerificationCaseDiscoverer,
) : BaseSemantifyrCommand("list", semantifyrLoader, fileExtensionProvider) {
    private val logger by loggerFactory()

    private val caseSpecificationOptions by VerificationCaseSpecificationOptionGroup(verificationCaseDiscoverer)
    private val tagOptions by TagOptionGroup()

    override fun help(context: Context): String {
        return "List the cases of a Semantifyr model."
    }

    override suspend fun run() {
        logger.info { "list model=$model libraries=$libraries" }

        checkInputs()
        val semantifyrModelContext = readModelContext()
        val cases = caseSpecificationOptions.collectVerificationCases(semantifyrModelContext, tagOptions.filter)

        echo("Found ${cases.size} verification case(s):")
        for (case in cases) {
            echo("  $case")
        }
    }
}
