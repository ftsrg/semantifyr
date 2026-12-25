/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.withDirectoryOnPath

plugins {
    id("hu.bme.mit.semantifyr.suites")
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(project(":benchmark"))
    implementation(project(":portfolios"))
    implementation(project(":sysml-wrapper"))
    implementation(libs.kotlinx.serialization.json)

    runtimeOnly(libs.slf4j.log4j)

    testImplementation(testFixtures(project(":benchmark")))
}

testing {
    suites {
        named<JvmTestSuite>("integrationTest") {
            dependencies {
                implementation(project())
                implementation(testFixtures(project(":sysml-frontend")))
            }
        }
    }
}

val librariesDirectory = layout.projectDirectory.dir("../models/libraries")

val evaluatedLibraries = tasks.register<Sync>("evaluatedLibraries") {
    into(layout.buildDirectory.dir("libraries"))
    from(librariesDirectory) {
        include("default/**", "topdown/**")
    }
    // a file of the variant comes first and replaces the one of the default library
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    listOf(
        "window",
        "interleaved",
    ).forEach { library ->
        into(library) {
            from("variants/$library", librariesDirectory.dir("default"))
        }
    }
}

tasks.withType<Test>().configureEach {
    withDirectoryOnPath(artifactsOf("node-directory", ":sysml-wrapper"))
}

tasks.named<Test>("integrationTest") {
    inputs.files(evaluatedLibraries).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("models").withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.register<JavaExec>("benchmark") {
    group = "benchmark"
    description = "Runs the benchmark named in --args: ModelBenchmark, FamilyBenchmark, or VariantBenchmark."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "hu.bme.mit.semantifyr.benchmark.BenchmarkRunnerKt"

    withDirectoryOnPath(artifactsOf("theta-xsts-cli", ":theta-executor"))
    withDirectoryOnPath(artifactsOf("node-directory", ":sysml-wrapper"))
    val launchers = artifactsOf("application-distribution", ":sysml-cli")
    inputs.files(launchers).withPathSensitivity(PathSensitivity.RELATIVE)
    val languageLaunchers = artifactsOf("application-distribution", ":semantifyr-cli")
    inputs.files(languageLaunchers).withPathSensitivity(PathSensitivity.RELATIVE)
    val libraries = files(evaluatedLibraries)
    inputs.files(libraries).withPathSensitivity(PathSensitivity.RELATIVE)

    val outputDirectory = layout.buildDirectory.dir("benchmark")
    val runexec = providers.gradleProperty("runexec")
    val settings = layout.settingsDirectory.file(providers.gradleProperty("settings"))
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOfNotNull(
            "-Dbenchmark.output=${outputDirectory.get()}",
            "-Dbenchmark.launcher=${launchers.singleFile.resolve("semantifyr-sysml/bin/semantifyr-sysml")}",
            "-Dbenchmark.languageLauncher=${languageLaunchers.singleFile.resolve("semantifyr/bin/semantifyr")}",
            "-Dbenchmark.libraries=${libraries.singleFile}",
            settings.orNull?.let {
                "-Dbenchmark.settings=$it"
            },
            runexec.orNull?.let {
                "-Dbenchmark.runexec=$it"
            },
        )
    }
    doNotTrackState("a benchmark always runs and its numbers never come from the build cache")
}

tasks.register<JavaExec>("benchmarkData") {
    group = "benchmark"
    description = "Writes the data files of the run files named in --args after the output directory."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "hu.bme.mit.semantifyr.frontends.sysml.benchmark.DataFilesKt"
    workingDir = layout.settingsDirectory.asFile
}
