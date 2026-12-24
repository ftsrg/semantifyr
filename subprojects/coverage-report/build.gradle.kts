/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.artifactsOf

plugins {
    id("hu.bme.mit.semantifyr.jvm")
    kotlin("jvm")
}

val editorCommon = artifactsOf("npm-package", ":semantifyr-editor-common")
val grammar = artifactsOf("textmate-grammar", ":oxsts.lang")
val logo = artifactsOf("logo", ":branding")

dependencies {
    api(project(":coverage"))

    implementation(libs.kotlinx.html)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":coverage-recording")))
}

tasks.processResources {
    from(editorCommon) {
        include("look/tokens.css", "look/fonts/*-latin-*-normal.woff2")
        exclude("**/*-latin-ext-*")
        into("coverage")
    }
    from(grammar) {
        into("coverage")
    }
    from(logo) {
        into("coverage")
    }
}
