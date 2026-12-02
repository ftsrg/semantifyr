/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.theta")
    id("hu.bme.mit.semantifyr.suites")
    kotlin("jvm")
}

dependencies {
    api(project(":gamma.lang"))
    api(project(":verifier"))

    implementation(project(":logging"))
    implementation(project(":utils"))

    testImplementation(testFixtures(project(":gamma.lang")))
    testImplementation(testFixtures(project(":verifier")))
    testImplementation(libs.kotlinx.serialization.json)

    testFixturesApi(project(":corpus-check"))
    testFixturesApi(libs.junit.params)
    testFixturesImplementation(project(":logging"))
    testFixturesImplementation(project(":portfolios"))
    testFixturesImplementation(testFixtures(project(":verifier")))
    testFixturesImplementation(libs.junit.api)
}

val librariesDirectory = layout.projectDirectory.dir("../models/libraries")

tasks.processResources {
    from(librariesDirectory)
}

tasks.withType<Test>().configureEach {
    inputs.files(
        layout.projectDirectory.dir("../models").asFileTree.matching {
            include(
                "corpus/**",
                "examples/**",
                "semantics/**",
                "smoke/**",
                "tests/**",
            )
        },
    ).withPathSensitivity(PathSensitivity.RELATIVE)
}
