/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import java.nio.file.Path

sealed class WorkspaceLayout {
    data object SingleFile : WorkspaceLayout()
    data class WithLibrary(
        val libraryRelativePath: Path,
        val libraryName: String? = null,
        val workspaceTargetName: String = "Library",
    ) : WorkspaceLayout()
}

enum class Language(val id: String) {
    Oxsts("oxsts"),
    Gamma("gamma"),
}

data class Flavor(
    val id: String,
    val displayName: String,
    val description: String,
    val language: Language,
    val workspaceLayout: WorkspaceLayout,
    val verificationCommand: String,
    val validateWitnessCommand: String? = null,
    val validateWitnessByCase: Boolean = false,
    val discoveryCommand: String,
    val compiledOxstsCommand: String? = null,
    val navigationCommands: List<String> = emptyList(),
    // the SysML library flavor's editor also opens SysML
    val editorLanguageIds: List<String> = listOf(language.id),
) {
    fun sessionLanguageOf(requested: String?): String {
        return editorLanguageIds.firstOrNull {
            it == requested
        } ?: language.id
    }

    val library: String?
        get() {
            return (workspaceLayout as? WorkspaceLayout.WithLibrary)?.libraryRelativePath?.toString()
        }

    val libraryName: String?
        get() {
            return (workspaceLayout as? WorkspaceLayout.WithLibrary)?.libraryName
        }

    val commands: List<String>
        get() {
            return listOfNotNull(
                discoveryCommand,
                verificationCommand,
                validateWitnessCommand,
                compiledOxstsCommand,
            ) + navigationCommands
        }
}

private val oxstsNavigationCommands = listOf(
    "oxsts.redefinable.redefined.navigate",
    "oxsts.redefinable.redefiners.navigate",
)

object FlavorRegistry {
    val flavors = listOf(
        Flavor(
            id = "oxsts",
            displayName = "Semantifyr",
            description = "Semantifyr's language for semantics",
            language = Language.Oxsts,
            workspaceLayout = WorkspaceLayout.SingleFile,
            verificationCommand = "oxsts.case.verify",
            validateWitnessCommand = "oxsts.case.validateWitness",
            discoveryCommand = "oxsts.case.discover",
            navigationCommands = oxstsNavigationCommands,
        ),
        Flavor(
            id = "oxsts-with-gamma-library",
            displayName = "Semantifyr with the Gamma library",
            description = "Gamma's semantics",
            language = Language.Oxsts,
            workspaceLayout = WorkspaceLayout.WithLibrary(
                libraryRelativePath = Path.of("gamma"),
                libraryName = "Gamma",
            ),
            verificationCommand = "oxsts.case.verify",
            validateWitnessCommand = "oxsts.case.validateWitness",
            discoveryCommand = "oxsts.case.discover",
            navigationCommands = oxstsNavigationCommands,
        ),
        Flavor(
            id = "oxsts-with-sysml-library",
            displayName = "Semantifyr with the SysML v2 library",
            description = "SysML v2's semantics",
            language = Language.Oxsts,
            workspaceLayout = WorkspaceLayout.WithLibrary(
                libraryRelativePath = Path.of("sysml"),
                libraryName = "SysML v2",
            ),
            verificationCommand = "oxsts.case.verify",
            validateWitnessCommand = "oxsts.case.validateWitness",
            discoveryCommand = "oxsts.case.discover",
            navigationCommands = oxstsNavigationCommands,
            editorLanguageIds = listOf(
                Language.Oxsts.id,
                "sysml",
            ),
        ),
        Flavor(
            id = "gamma",
            displayName = "Gamma",
            description = "The Gamma Statechart Composition Framework",
            language = Language.Gamma,
            workspaceLayout = WorkspaceLayout.WithLibrary(
                libraryRelativePath = Path.of("gamma"),
            ),
            verificationCommand = "gamma.case.verify",
            validateWitnessCommand = "gamma.witness.validate",
            validateWitnessByCase = true,
            discoveryCommand = "gamma.case.discover",
            compiledOxstsCommand = "gamma.compiled.oxsts",
        ),
    )

    private val byId = flavors.associateBy {
        it.id
    }

    fun get(id: String): Flavor? {
        return byId[id]
    }
}
