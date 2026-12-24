/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.jvm")
    kotlin("jvm")
    kotlin("plugin.serialization")
}

configurations.api {
    // Refinery's platform raises the EMF versions, which come from the Xtext BOM
    exclude(group = "tools.refinery", module = "refinery-bom-dependencies")
}

dependencies {
    api(libs.guice.extensions.assistedinject)
    api(libs.kotlinx.serialization.core)

    api(libs.refinery.logic)
    api(libs.refinery.store)
    api(libs.refinery.store.query)

    api(project(":guice-common"))
    api(project(":oxsts.lang"))

    implementation(project(":logging"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.refinery.store.query.interpreter) {
        // reload4j already provides the log4j 1 API that Xtext configures
        exclude(group = "org.slf4j", module = "log4j-over-slf4j")
    }

    testImplementation(testFixtures(project(":oxsts.lang")))
}
