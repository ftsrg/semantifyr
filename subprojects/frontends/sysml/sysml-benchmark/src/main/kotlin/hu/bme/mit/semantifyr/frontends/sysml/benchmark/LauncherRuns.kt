/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorChoice
import hu.bme.mit.semantifyr.benchmark.BenchmarkEnvironment
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.benchmark.MeasuredProcesses
import hu.bme.mit.semantifyr.benchmark.benchmarkJson
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.verifier.VerificationReport
import hu.bme.mit.semantifyr.verifier.VerificationResult
import hu.bme.mit.semantifyr.verifier.discovery.ManifestCase
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.walk
import kotlin.io.path.writeText

const val FRONTEND_SPAN = "frontend"

class MeasuredModel(
    val name: String,
    val size: Int?,
    val file: Path,
    val cases: List<ManifestCase>,
) {
    override fun toString(): String {
        return listOfNotNull(name, size).joinToString("-")
    }
}

class LauncherRuns(
    private val settings: Settings,
    private val launcher: String,
    private val environment: BenchmarkEnvironment,
    private val run: BenchmarkRun<VerificationResult?>,
) {
    private val home = environment.nextDirectory()

    private val launcherEnvironment = listOf(
        "env",
        // runexec gives a run an empty home, where Uppaal finds no licence
        "HOME=${System.getProperty("user.home")}",
        "JAVA_HOME=${System.getProperty("java.home")}",
        "SEMANTIFYR_SYSML_OPTS=\"-Duser.home=$home\"",
        "SEMANTIFYR_OPTS=\"-Duser.home=$home\"",
    )

    fun prepare() {
        run.record(SettingsSource(settings))
        run.record(BackendVersions)
        unpackLibraries()
    }

    // the launcher and the frontend unpack their libraries at first use, which no measured run may pay for
    private fun unpackLibraries() {
        val directory = environment.nextDirectory()
        val file = directory.resolve("parts.sysml")
        file.writeText(ModelFamily.Parts.model(SMALLEST_SIZE))
        val model = MeasuredModel("parts", SMALLEST_SIZE, file, ModelFamily.cases)
        val cell = cellsOf(model).first()
        val measured = environment.inThisJvm(settings.processTimeLimit) { measurement ->
            verify(measurement.measured().processes, cell, listOf(launcher, "verify"), file)
        }
        check(measured.failure == null) {
            "the launcher does not run: ${measured.failure?.stackTrace}"
        }
        SysMLv2Compiler(directory).compile(file, directory.resolve("compiled").resolve("parts.semantifyr"))
    }

    fun cellsOf(model: MeasuredModel): List<VerificationCell> {
        return model.cases.flatMap { case ->
            settings.optimizations.flatMap { optimization ->
                settings.backends.map { backend ->
                    VerificationCell(model.name, model.size, case.name, case.verdict, optimization, backend)
                }
            }
        }
    }

    fun measureFrontend(model: MeasuredModel) {
        repeat(settings.repetitions) {
            val measured = environment.inThisJvm<VerificationResult?> { measurement ->
                val instruments = measurement.measured()
                val directory = instruments.processes.directory
                val source = copyAlone(model.file, directory)
                instruments.spans.measure(FRONTEND_SPAN) {
                    SysMLv2Compiler(directory).compile(source, directory.resolve("compiled").resolve("${model.name}.semantifyr"))
                }
                null
            }
            run.add<Cell>(environment, "$model/frontend", FrontendCell(model.name, model.size), measured)
        }
    }

    // every library gives its meaning to the same translation
    fun translate(model: MeasuredModel): Path {
        val directory = environment.nextDirectory()
        val translated = directory.resolve("${model.name}.semantifyr")
        val errors = directory.resolve("launcher.err")
        val command = launcherEnvironment + listOf(launcher, "compile", "--output", translated.toString(), copyAlone(model.file, directory).toString())
        val observation = environment.runexec.run(command, directory, directory.resolve("launcher.out"), errors, settings.processTimeLimit, settings.memoryLimitBytes)
        check(observation.exitCode == 0) {
            "the launcher does not translate ${model.file}: ${errors.readText()}"
        }
        return translated
    }

    fun decides(cell: VerificationCell, model: MeasuredModel): Boolean {
        return decides(cell, nameOf(cell)) { processes ->
            verify(processes, cell, listOf(launcher, "verify"), copyAlone(model.file, processes.directory))
        }
    }

    fun decides(
        cell: VariantCell,
        verifyCommand: List<String>,
        translated: Path,
    ): Boolean {
        return decides(cell, "${cell.library}/${nameOf(cell.verification)}") { processes ->
            verify(processes, cell.verification, verifyCommand, translated)
        }
    }

    private fun nameOf(cell: VerificationCell): String {
        val model = listOfNotNull(cell.model, cell.size).joinToString("-")
        return "$model/${cell.case}/${cell.optimization.wireName}/${cell.backend}"
    }

    // a case is decided when every repetition decides it, so the first that does not is the last
    private fun decides(
        cell: Cell,
        name: String,
        verify: (MeasuredProcesses) -> VerificationResult?,
    ): Boolean {
        repeat(settings.repetitions) {
            val measured = environment.inThisJvm(settings.processTimeLimit) { measurement ->
                verify(measurement.measured().processes)
            }
            run.add(environment, name, cell, measured)
            if (outcomeOf(run.repetitions.last()) != Outcome.Decided) {
                return false
            }
        }
        return true
    }

    // the frontend compiles a model with every model beside it
    private fun copyAlone(file: Path, directory: Path): Path {
        return file.copyTo(directory.resolve("model").createDirectories().resolve(file.name))
    }

    private fun verify(
        processes: MeasuredProcesses,
        cell: VerificationCell,
        verifyCommand: List<String>,
        model: Path,
    ): VerificationResult? {
        home.resolve(".semantifyr").resolve("sysml-cache").toFile().deleteRecursively()
        val artifacts = processes.directory.resolve("artifacts")
        val errors = processes.directory.resolve("launcher.err")
        val observation = processes.run(commandOf(cell, verifyCommand, model, artifacts), processes.directory, processes.directory.resolve("launcher.out"), errors, settings.memoryLimitBytes)
        val report = artifacts.walk().firstOrNull {
            it.name == "report.json"
        }?.readText()
        artifacts.toFile().deleteRecursively()
        if (report == null) {
            check(observation.terminationReason != null) {
                "the launcher left no report and exited with ${observation.exitCode}: ${errors.readText()}"
            }
            return null
        }
        return benchmarkJson.decodeFromString<VerificationReport>(report).result
    }

    private fun commandOf(
        cell: VerificationCell,
        verifyCommand: List<String>,
        model: Path,
        artifacts: Path,
    ): List<String> {
        val hidden = Backends.all.filter {
            cell.backend != PORTFOLIO && cell.backend != it.id
        }
        val thetaExecutor = if (Backends.Theta in hidden) {
            ThetaExecutorChoice.Shell
        } else {
            settings.thetaExecutor
        }
        val path = "PATH=${standInsFor(cell.backend, hidden.map { it.binary })}:${System.getenv("PATH")}"
        return launcherEnvironment + path + verifyCommand + listOf(
            "--case-name",
            "semantifyr::sysml::model::${cell.case}",
            "--optimization",
            cell.optimization.wireName,
            "--theta-executor",
            thetaExecutor.wireName,
            "--timeout-seconds",
            settings.caseTimeLimit.inWholeSeconds.toString(),
            "--artifact-directory",
            artifacts.toString(),
            model.toString(),
        )
    }

    // a tool that fails its probe counts as not installed, which leaves one backend of the default portfolio
    private fun standInsFor(backend: String, binaries: List<String>): Path {
        val directory = home.resolve("only-$backend").createDirectories()
        for (binary in binaries) {
            val standIn = directory.resolve(binary)
            standIn.writeText("#!/bin/sh\nexit 1\n")
            standIn.setPosixFilePermissions(PosixFilePermissions.fromString("rwx------"))
        }
        return directory
    }
}
