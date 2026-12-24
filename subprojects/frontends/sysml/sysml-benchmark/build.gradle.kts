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
}

dependencies {
    implementation(project(":verifier"))

    testImplementation(project(":sysml-wrapper"))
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
