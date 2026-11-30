/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.suites")
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(project(":logging"))

    api(project(":verifier"))
    api(project(":theta-backend"))
    api(project(":uppaal-backend"))
    api(project(":nuxmv-backend"))
    api(project(":spin-backend"))

    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)

}

tasks.test {
    val manifest = isolated.rootProject.projectDirectory.file("subprojects/semantifyr-vscode/package.json")
    inputs.file(manifest).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("semantifyr.vscodeManifest", projectDir.toPath().relativize(manifest.asFile.toPath()).toString())
}
