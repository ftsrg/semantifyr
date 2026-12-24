/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.jvm")
}

dependencies {
    api(platform(libs.xtext.bom))
    api(libs.guice)
    api(libs.xtext.core)
}
