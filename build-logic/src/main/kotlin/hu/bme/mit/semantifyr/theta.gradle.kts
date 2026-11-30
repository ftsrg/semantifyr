/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr

import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.runsWith

plugins {
    id("hu.bme.mit.semantifyr.jvm")
}

tasks.withType<Test>().configureEach {
    runsWith(artifactsOf("theta-xsts-cli", ":theta-executor"))
}
