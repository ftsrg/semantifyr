/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr

import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.withDirectoryOnPath

plugins {
    id("hu.bme.mit.semantifyr.jvm")
}

tasks.withType<Test>().configureEach {
    withDirectoryOnPath(artifactsOf("theta-xsts-cli", ":theta-executor"))
}
