/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.benchmark.CodeRevision
import hu.bme.mit.semantifyr.benchmark.Host
import hu.bme.mit.semantifyr.benchmark.Repetition
import hu.bme.mit.semantifyr.benchmark.benchmarkJson
import hu.bme.mit.semantifyr.compiler.pipeline.context.CompilationMetrics
import hu.bme.mit.semantifyr.compiler.pipeline.context.ModelSize
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.verifier.VerificationResult
import kotlin.time.Duration
import kotlin.time.DurationUnit

class Verification(
    val cell: VerificationCell,
    repetitions: List<Repetition<VerificationResult?>>,
) {
    val outcome = repetitions.map {
        outcomeOf(it)
    }.firstOrNull {
        it != Outcome.Decided
    } ?: Outcome.Decided

    private val results = repetitions.mapNotNull {
        it.measuredCall?.result
    }

    val verdicts: Set<VerificationVerdict> = if (outcome == Outcome.Decided) {
        results.map {
            it.verdict
        }.toSet()
    } else {
        emptySet()
    }

    val compiledSize: ModelSize? = results.map {
        it.metrics.verifier.compilation
    }.firstOrNull {
        it != CompilationMetrics()
    }?.flattenedSize

    val runSeconds = medianIfDecided(
        repetitions.mapNotNull { repetition ->
            repetition.measuredCall?.processes?.single()?.wallTimeSeconds
        },
    )

    val compilerSeconds = medianIfDecided(
        results.map {
            seconds(it.metrics.verifier.compilationDuration)
        },
    )

    val backendSeconds = medianIfDecided(
        results.map {
            seconds(it.metrics.verifier.portfolioDuration)
        },
    )

    private fun medianIfDecided(values: List<Double>): Double? {
        return if (outcome == Outcome.Decided) {
            medianOrNull(values)
        } else {
            null
        }
    }

    private fun seconds(duration: Duration): Double {
        return duration.toDouble(DurationUnit.SECONDS)
    }
}

// one case on one backend, compiled with the optimizer on and off
class OptimizerPair(
    val with: Verification,
    val without: Verification,
) {
    val decidedBothWays = with.outcome == Outcome.Decided && without.outcome == Outcome.Decided

    fun factor(value: (Verification) -> Number?): Double? {
        val reduced = value(with)?.toDouble() ?: return null
        val unreduced = value(without)?.toDouble() ?: return null
        return (unreduced / reduced).takeIf {
            it.isFinite()
        }
    }
}

private data class ModelColumn(
    val model: String,
    val optimization: OptimizationPreset,
    val backend: String,
)

private data class ModelCase(
    val model: String,
    val size: Int?,
    val case: String,
)

class Campaign(
    runs: List<BenchmarkRun<VerificationResult?>>,
) {
    private val repetitions = runs.flatMap { run ->
        run.repetitions.map {
            benchmarkJson.decodeFromJsonElement(Cell.serializer(), run.configurations.getValue(it.configuration)) to it
        }
    }.groupBy({ it.first }, { it.second })

    private val verifications = repetitions.mapNotNull { (cell, repetitions) ->
        (cell as? VerificationCell)?.let {
            Verification(it, repetitions)
        }
    }

    val libraryChanges = runs.flatMap {
        it.context(LibraryChanges(emptyList())).orEmpty()
    }.distinct()

    private val columns = verifications.filter {
        it.cell.size == null
    }.groupBy {
        ModelColumn(it.cell.model, it.cell.optimization, it.cell.backend)
    }

    init {
        val origins = runs.map {
            listOf(it.context(CodeRevision), it.context(Host))
        }.distinct()
        require(origins.size == 1) {
            "the run files come from several revisions or hosts: $origins"
        }
    }

    fun modelRows(): List<ModelRow> {
        return columns.map { (column, cases) ->
            fun countOf(outcome: Outcome): Int {
                return cases.count {
                    it.outcome == outcome
                }
            }
            ModelRow(
                model = column.model,
                optimization = column.optimization,
                backend = column.backend,
                cases = cases.size,
                decided = countOf(Outcome.Decided),
                refused = countOf(Outcome.Refused),
                undecided = countOf(Outcome.Undecided),
                cut = countOf(Outcome.Cut),
                failed = countOf(Outcome.Failed),
                medianSeconds = medianOrNull(
                    cases.mapNotNull {
                        it.runSeconds
                    },
                ),
            )
        }
    }

    fun shareRows(): List<ShareRow> {
        return columns.mapNotNull { (column, cases) ->
            val decided = cases.filter {
                it.outcome == Outcome.Decided
            }
            val frontendSeconds = frontendSeconds(column.model, null)
            if (decided.isEmpty() || frontendSeconds == null) {
                return@mapNotNull null
            }
            val runSeconds = decided.mapNotNull {
                it.runSeconds
            }.average()
            val compilerSeconds = decided.mapNotNull {
                it.compilerSeconds
            }.average()
            val backendSeconds = decided.mapNotNull {
                it.backendSeconds
            }.average()
            ShareRow(
                model = column.model,
                optimization = column.optimization,
                backend = column.backend,
                decided = decided.size,
                meanSeconds = runSeconds,
                frontendShare = frontendSeconds / runSeconds,
                compilerShare = compilerSeconds / runSeconds,
                backendShare = backendSeconds / runSeconds,
            )
        }
    }

    fun optimizerRows(): List<OptimizerRow> {
        return columns.keys.filter {
            it.optimization == OptimizationPreset.All
        }.mapNotNull { column ->
            val pairs = optimizerPairs(column)
            if (pairs.isEmpty()) {
                return@mapNotNull null
            }
            val decidedBothWays = pairs.filter {
                it.decidedBothWays
            }
            OptimizerRow(
                model = column.model,
                backend = column.backend,
                cases = pairs.size,
                decidedBothWays = decidedBothWays.size,
                decidedOnlyWith = pairs.count {
                    it.with.outcome == Outcome.Decided && !it.decidedBothWays
                },
                decidedOnlyWithout = pairs.count {
                    it.without.outcome == Outcome.Decided && !it.decidedBothWays
                },
                variablesFactor = medianFactor(pairs) {
                    it.compiledSize?.variables
                },
                operationsFactor = medianFactor(pairs) {
                    it.compiledSize?.operations
                },
                expressionsFactor = medianFactor(pairs) {
                    it.compiledSize?.expressions
                },
                compilerFactor = medianFactor(decidedBothWays) {
                    it.compilerSeconds
                },
                backendFactor = medianFactor(decidedBothWays) {
                    it.backendSeconds
                },
                runFactor = medianFactor(decidedBothWays) {
                    it.runSeconds
                },
            )
        }
    }

    // the cases that only one way decides
    fun optimizerCaseRows(): List<OptimizerCaseRow> {
        return columns.keys.filter {
            it.optimization == OptimizationPreset.All
        }.flatMap {
            optimizerPairs(it)
        }.filter {
            (it.with.outcome == Outcome.Decided) != (it.without.outcome == Outcome.Decided)
        }.map {
            OptimizerCaseRow(it.with.cell.model, it.with.cell.case, it.with.cell.backend, it.with.outcome, it.without.outcome)
        }
    }

    fun familyRows(): List<FamilyRow> {
        return verifications.mapNotNull {
            val size = it.cell.size ?: return@mapNotNull null
            FamilyRow(
                family = it.cell.model,
                size = size,
                case = it.cell.case,
                optimization = it.cell.optimization,
                backend = it.cell.backend,
                outcome = it.outcome,
                variables = it.compiledSize?.variables,
                operations = it.compiledSize?.operations,
                expressions = it.compiledSize?.expressions,
                frontendSeconds = frontendSeconds(it.cell.model, size),
                compilerSeconds = it.compilerSeconds,
                backendSeconds = it.backendSeconds,
                runSeconds = it.runSeconds,
            )
        }
    }

    // every verdict on a case that got another one elsewhere, from the optimizer on or off, from another backend, or in its manifest
    fun disagreementRows(): List<DisagreementRow> {
        return verifications.groupBy {
            ModelCase(it.cell.model, it.cell.size, it.cell.case)
        }.values.filter { sameCase ->
            val expected = sameCase.mapNotNull {
                VerificationVerdict.entries.firstOrNull { verdict ->
                    verdict.name == it.cell.expectedVerdict.name
                }
            }
            val verdicts = sameCase.flatMap {
                it.verdicts
            } + expected
            verdicts.distinct().size > 1
        }.flatten().flatMap { verification ->
            verification.verdicts.map {
                DisagreementRow(
                    model = verification.cell.model,
                    size = verification.cell.size,
                    case = verification.cell.case,
                    expectedVerdict = verification.cell.expectedVerdict,
                    optimization = verification.cell.optimization,
                    backend = verification.cell.backend,
                    verdict = it,
                )
            }
        }
    }

    fun variantRows(): List<VariantRow> {
        return repetitions.mapNotNull { (cell, repetitions) ->
            if (cell !is VariantCell) {
                return@mapNotNull null
            }
            val verification = Verification(cell.verification, repetitions)
            VariantRow(
                model = cell.model,
                case = cell.verification.case,
                optimization = cell.verification.optimization,
                backend = cell.verification.backend,
                library = cell.library,
                outcome = verification.outcome,
                verdict = verification.verdicts.singleOrNull(),
                seconds = verification.runSeconds,
            )
        }
    }

    private fun optimizerPairs(column: ModelColumn): List<OptimizerPair> {
        val without = columns[column.copy(optimization = OptimizationPreset.None)].orEmpty().associateBy {
            it.cell.case
        }
        return columns.getValue(column).mapNotNull { with ->
            without[with.cell.case]?.let {
                OptimizerPair(with, it)
            }
        }
    }

    private fun medianFactor(pairs: List<OptimizerPair>, value: (Verification) -> Number?): Double? {
        return medianOrNull(
            pairs.mapNotNull {
                it.factor(value)
            },
        )
    }

    private fun frontendSeconds(model: String, size: Int?): Double? {
        return medianOrNull(
            repetitions[FrontendCell(model, size)].orEmpty().mapNotNull {
                it.measuredCall?.spanSeconds(FRONTEND_SPAN)
            },
        )
    }
}

fun medianOrNull(values: List<Double>): Double? {
    if (values.isEmpty()) {
        return null
    }
    val sorted = values.sorted()
    return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
}
