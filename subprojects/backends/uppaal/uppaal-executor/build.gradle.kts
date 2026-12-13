/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.executor")
    kotlin("jvm")
}

dependencies {
    api(project(":executor"))

    implementation(project(":utils"))
}
