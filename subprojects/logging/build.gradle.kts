/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

plugins {
    id("hu.bme.mit.semantifyr.jvm")
    kotlin("jvm")
}

dependencies {
    api(libs.kotlinx.coroutines.slf4j)
    api(libs.slf4j.api)
}
