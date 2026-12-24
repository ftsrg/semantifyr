/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.suites")
    kotlin("jvm")
}

dependencies {
    api(project(":coverage-recording"))

    implementation(project(":logging"))
    implementation(libs.kotlinx.coroutines.core)

    testFixturesApi(testFixtures(project(":coverage-recording")))

    testImplementation(testFixtures(project(":verifier")))
}
