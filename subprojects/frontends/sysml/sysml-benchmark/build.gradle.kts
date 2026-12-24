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

tasks.withType<Test>().configureEach {
    withDirectoryOnPath(artifactsOf("node-directory", ":sysml-wrapper"))
}

tasks.register<JavaExec>("benchmark") {
    group = "benchmark"
    description = "Runs the benchmark named in --args: ModelBenchmark or FamilyBenchmark."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "hu.bme.mit.semantifyr.benchmark.BenchmarkRunnerKt"

    withDirectoryOnPath(artifactsOf("theta-xsts-cli", ":theta-executor"))
    withDirectoryOnPath(artifactsOf("node-directory", ":sysml-wrapper"))
    val launchers = artifactsOf("application-distribution", ":sysml-cli")
    inputs.files(launchers).withPathSensitivity(PathSensitivity.RELATIVE)

    val outputDirectory = layout.buildDirectory.dir("benchmark")
    val runexec = providers.gradleProperty("runexec")
    val settings = providers.gradleProperty("settings").map {
        layout.settingsDirectory.file(it)
    }
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOfNotNull(
            "-Dbenchmark.output=${outputDirectory.get()}",
            "-Dbenchmark.launcher=${launchers.singleFile.resolve("semantifyr-sysml/bin/semantifyr-sysml")}",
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
