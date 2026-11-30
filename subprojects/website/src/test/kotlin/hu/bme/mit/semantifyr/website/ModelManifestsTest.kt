/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.website

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText

class ModelManifestsTest {

    @Serializable
    data class Manifest(
        val models: List<Model>,
    )

    @Serializable
    data class Model(
        val file: String,
        val cases: List<Case>,
    )

    @Serializable
    data class Case(
        val name: String,
    )

    companion object {
        private val manifestFormat = Json {
            ignoreUnknownKeys = true
        }

        @JvmStatic
        fun manifestDirectories(): List<Path> {
            return listOf(
                Path("models", "examples"),
                Path("models", "tutorial"),
            )
        }
    }

    private val caseDeclaration = Regex("""@VerificationCase\s+(?:@\w+(?:\([^)]*\))?\s+)*class\s+(\w+)""")
    private val comment = Regex("""/\*.*?\*/|//[^\n]*""", RegexOption.DOT_MATCHES_ALL)

    private fun declaredCases(model: Path): List<String> {
        val source = model.readText().replace(comment, "")
        return caseDeclaration.findAll(source).map {
            it.groupValues[1]
        }.toList()
    }

    @ParameterizedTest
    @MethodSource("manifestDirectories")
    fun `the manifest lists exactly the cases its model files declare`(directory: Path) {
        manifestFormat.decodeFromString<Manifest>(directory.resolve("manifest.json").readText()).models.forEach { model ->
            assertThat(
                model.cases.map {
                    it.name
                },
            ).describedAs(model.file).containsExactlyElementsOf(declaredCases(directory.resolve(model.file)))
        }
    }
}
