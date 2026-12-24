/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.readsTestModels

plugins {
    id("hu.bme.mit.semantifyr.distribution-test")
    kotlin("jvm")
    kotlin("plugin.serialization")
}

val editorCommon = artifactsOf("npm-package", ":semantifyr-editor-common")
val logo = artifactsOf("logo", ":branding")

dependencies {
    implementation(project(":coverage"))
    implementation(project(":logging"))
    implementation(project(":portfolios"))
    implementation(libs.kotlinx.html)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":cli-common")))
    testImplementation(libs.log4j.api)
    testImplementation(libs.log4j.core)
    testImplementation(libs.mordant.core)
}

application {
    mainClass = "hu.bme.mit.semantifyr.cli.SemantifyrCliKt"
    applicationName = "semantifyr"
}

tasks.processResources {
    from(editorCommon) {
        include("look/tokens.css", "look/fonts/*-latin-*-normal.woff2")
        exclude("**/*-latin-ext-*")
        into("coverage")
    }
    from(logo) {
        into("coverage")
    }
}

tasks.named<Test>("test") {
    readsTestModels()
}

tasks.named("endToEndTest") {
    inputs.file(isolated.rootProject.projectDirectory.file("oxsts-test-models/smoke/smoke.semantifyr")).withPathSensitivity(PathSensitivity.RELATIVE)
}
