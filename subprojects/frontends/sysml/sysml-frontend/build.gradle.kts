/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.withDirectoryOnPath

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
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":portfolios"))

    testFixturesApi(project(":coverage-recording"))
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
    withDirectoryOnPath(artifactsOf("node-directory", ":sysml-wrapper"))
    inputs.dir(layout.projectDirectory.dir("../models")).withPathSensitivity(PathSensitivity.RELATIVE)
}
