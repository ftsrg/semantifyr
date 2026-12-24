/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.semantifyrArtifact
import org.apache.tools.ant.taskdefs.condition.Os

plugins {
    id("hu.bme.mit.semantifyr.distribution-test")
    kotlin("jvm")
}

dependencies {
    implementation(project(":gamma-frontend"))
    implementation(project(":logging"))
    implementation(project(":portfolios"))

    testImplementation(project(":coverage"))
    testImplementation(testFixtures(project(":cli-common")))
    testImplementation(libs.mordant.core)
}

application {
    mainClass = "hu.bme.mit.semantifyr.frontends.gamma.cli.SemantifyrGammaCliKt"
    applicationName = "semantifyr-gamma"
}

distributions.main {
    contents {
        from(layout.projectDirectory.dir("../models/libraries/default")) {
            into("libraries/gamma")
        }
    }
}

listOf(
    "test",
    "endToEndTest",
).forEach {
    tasks.named(it) {
        inputs.file(layout.projectDirectory.file("../models/smoke/smoke.gamma")).withPathSensitivity(PathSensitivity.RELATIVE)
    }
}

val smokeSourceFile = layout.projectDirectory.file("../models/smoke/smoke.gamma")
val compiledSmokeFile = layout.buildDirectory.file("compiled-smoke/smoke.semantifyr")

val compileGammaSmoke = tasks.register<Exec>("compileGammaSmoke") {
    val installation = tasks.installDist.map {
        it.destinationDir
    }
    val windows = Os.isFamily(Os.FAMILY_WINDOWS)
    inputs.dir(installation).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(smokeSourceFile).withPathSensitivity(PathSensitivity.NAME_ONLY)
    outputs.file(compiledSmokeFile)
    outputs.cacheIf {
        true
    }
    dependsOn(tasks.installDist)
    args("compile", smokeSourceFile.asFile.absolutePath, "-o", compiledSmokeFile.get().asFile.absolutePath)
    doFirst {
        executable = installation.get().resolve(if (windows) "bin/semantifyr-gamma.bat" else "bin/semantifyr-gamma").absolutePath
    }
}

configurations.consumable("compiledSmokeElements") {
    attributes(semantifyrArtifact("compiled-smoke"))
    outgoing.artifact(compiledSmokeFile) {
        builtBy(compileGammaSmoke)
    }
}
