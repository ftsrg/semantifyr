/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.benchmark.benchmarkJson
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.verifier.VerificationResult
import hu.bme.mit.semantifyr.verifier.discovery.ManifestVerdict
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeLines

@Serializable
data class ModelRow(
    val model: String,
    val optimization: OptimizationPreset,
    val backend: String,
    val cases: Int,
    val decided: Int,
    val refused: Int,
    val undecided: Int,
    val cut: Int,
    val failed: Int,
    val medianSeconds: Double?,
)

@Serializable
data class ShareRow(
    val model: String,
    val optimization: OptimizationPreset,
    val backend: String,
    val decided: Int,
    val meanSeconds: Double,
    val frontendShare: Double,
    val compilerShare: Double,
    val backendShare: Double,
)

@Serializable
data class OptimizerRow(
    val model: String,
    val backend: String,
    val cases: Int,
    val decidedBothWays: Int,
    val decidedOnlyWith: Int,
    val decidedOnlyWithout: Int,
    val variablesFactor: Double?,
    val operationsFactor: Double?,
    val expressionsFactor: Double?,
    val compilerFactor: Double?,
    val backendFactor: Double?,
    val runFactor: Double?,
)

@Serializable
data class OptimizerCaseRow(
    val model: String,
    val case: String,
    val backend: String,
    val with: Outcome,
    val without: Outcome,
)

@Serializable
data class FamilyRow(
    val family: String,
    val size: Int,
    val case: String,
    val optimization: OptimizationPreset,
    val backend: String,
    val outcome: Outcome,
    val variables: Int?,
    val operations: Int?,
    val expressions: Int?,
    val frontendSeconds: Double?,
    val compilerSeconds: Double?,
    val backendSeconds: Double?,
    val runSeconds: Double?,
)

@Serializable
data class DisagreementRow(
    val model: String,
    val size: Int?,
    val case: String,
    val expectedVerdict: ManifestVerdict,
    val optimization: OptimizationPreset,
    val backend: String,
    val verdict: VerificationVerdict,
)

@Serializable
data class VariantRow(
    val model: String,
    val case: String,
    val optimization: OptimizationPreset,
    val backend: String,
    val library: String,
    val outcome: Outcome,
    val verdict: VerificationVerdict?,
    val seconds: Double?,
)

fun main(arguments: Array<String>) {
    val directory = Path(arguments.first()).createDirectories()
    val campaign = Campaign(
        arguments.drop(1).map {
            benchmarkJson.decodeFromString(BenchmarkRun.serializer(VerificationResult.serializer().nullable), Path(it).readText())
        },
    )
    writeTable(directory.resolve("models.csv"), ModelRow.serializer(), campaign.modelRows())
    writeTable(directory.resolve("shares.csv"), ShareRow.serializer(), campaign.shareRows())
    writeTable(directory.resolve("optimizer.csv"), OptimizerRow.serializer(), campaign.optimizerRows())
    writeTable(directory.resolve("optimizer-cases.csv"), OptimizerCaseRow.serializer(), campaign.optimizerCaseRows())
    writeTable(directory.resolve("families.csv"), FamilyRow.serializer(), campaign.familyRows())
    writeTable(directory.resolve("disagreements.csv"), DisagreementRow.serializer(), campaign.disagreementRows())
    writeTable(directory.resolve("variants.csv"), VariantRow.serializer(), campaign.variantRows())
    writeTable(directory.resolve("library-changes.csv"), LibraryChange.serializer(), campaign.libraryChanges)
}

private fun <T> writeTable(
    file: Path,
    serializer: KSerializer<T>,
    rows: List<T>,
) {
    val columns = List(serializer.descriptor.elementsCount) {
        serializer.descriptor.getElementName(it)
    }
    val lines = rows.map { row ->
        val values = benchmarkJson.encodeToJsonElement(serializer, row).jsonObject
        columns.joinToString(",") {
            values.getValue(it).jsonPrimitive.contentOrNull.orEmpty()
        }
    }
    file.writeLines(listOf(columns.joinToString(",")) + lines)
}
