/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.runsWith

plugins {
    id("hu.bme.mit.semantifyr.theta")
    id("hu.bme.mit.semantifyr.suites")
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    api(project(":sysml-wrapper"))
    api(project(":verifier"))

    implementation(project(":logging"))
    implementation(libs.kotlinx.coroutines.core)

    testFixturesApi(project(":corpus-check"))
    testFixturesImplementation(project(":logging"))
    testFixturesImplementation(testFixtures(project(":verifier")))
    testFixturesImplementation(libs.assertj.core)
    testFixturesImplementation(libs.kotlinx.serialization.json)
}

val librariesDirectory = layout.projectDirectory.dir("../models/libraries")

tasks.processResources {
    from(librariesDirectory)
}

tasks.withType<Test>().configureEach {
    runsWith(artifactsOf("node-directory", ":sysml-wrapper"))
    listOf(
        "examples",
        "semantics",
        "smoke",
        "tests",
    ).forEach {
        inputs.dir(layout.projectDirectory.dir("../models/$it")).withPathSensitivity(PathSensitivity.RELATIVE)
    }
}
