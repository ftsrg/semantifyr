/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr

import hu.bme.mit.semantifyr.gradle.backendRunService

plugins {
    id("hu.bme.mit.semantifyr.jvm")
}

val backendRunServiceProvider = backendRunService()

testing {
    suites {
        register<JvmTestSuite>("adapterTest") {
            dependencies {
                implementation(project())
            }

            targets.all {
                testTask.configure {
                    usesService(backendRunServiceProvider)
                    shouldRunAfter(suites.named("test"))
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn(testing.suites.named("adapterTest"))
}
