/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.gradle

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

abstract class BackendRunService : BuildService<BuildServiceParameters.None>

fun Project.backendRunService(): Provider<BackendRunService> {
    val backendRuns = providers.gradleProperty("backendRuns").map {
        it.toInt()
    }.orElse(1)

    return gradle.sharedServices.registerIfAbsent("backendRunService", BackendRunService::class.java) {
        maxParallelUsages.set(backendRuns)
    }
}
