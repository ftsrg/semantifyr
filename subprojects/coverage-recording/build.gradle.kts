/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.suites")
    kotlin("jvm")
}

sourceSets.register("benchmark") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

configurations.named("benchmarkImplementation") {
    extendsFrom(configurations.implementation.get(), configurations.api.get())
}

configurations.named("benchmarkRuntimeOnly") {
    extendsFrom(configurations.runtimeOnly.get())
}

dependencies {
    api(project(":coverage"))
    api(project(":verifier"))

    implementation(project(":logging"))
    implementation(libs.kotlinx.coroutines.core)

    "benchmarkImplementation"(project(":benchmark"))
    "benchmarkRuntimeOnly"(libs.slf4j.log4j)

    testFixturesImplementation(testFixtures(project(":verifier")))

    testImplementation(testFixtures(project(":verifier")))
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.named("check") {
    dependsOn("benchmarkClasses")
}

tasks.register<JavaExec>("benchmark") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Measures what recording adds to the compilation of the cases of -PbenchmarkModel, whose library is -PbenchmarkLibrary."
    classpath = sourceSets["benchmark"].runtimeClasspath
    mainClass = "hu.bme.mit.semantifyr.benchmark.BenchmarkRunnerKt"
    args("CoverageCostBenchmark")
    systemProperty("log4j2.level", "info")
    systemProperty("benchmark.output", layout.buildDirectory.dir("benchmark").get().asFile.path)
    for ((property, name) in mapOf("benchmark.model" to "benchmarkModel", "benchmark.library" to "benchmarkLibrary", "benchmark.runexec" to "benchmarkRunexec")) {
        providers.gradleProperty(name).orNull?.let {
            systemProperty(property, it)
        }
    }
}
