/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import com.github.gradle.node.pnpm.task.PnpmTask
import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.backendRunService
import hu.bme.mit.semantifyr.gradle.readsPackage
import hu.bme.mit.semantifyr.gradle.registerPnpmCheck
import hu.bme.mit.semantifyr.gradle.semantifyrArtifact
import hu.bme.mit.semantifyr.gradle.withDirectoryOnPath

plugins {
    id("hu.bme.mit.semantifyr.nodejs")
}

val editorCommon = artifactsOf("npm-package", ":semantifyr-editor-common")
val languageServers = artifactsOf("application-distribution", ":oxsts.lang.ide", ":gamma.lang.ide")
val grammars = artifactsOf("textmate-grammar", ":oxsts.lang", ":gamma.lang")
val languageConfiguration = artifactsOf("language-configuration", ":oxsts.lang")
val icons = artifactsOf("vscode-icons", ":branding")

val extensionVersion = version.toString()

val cloneIcons = tasks.register<Sync>("cloneIcons") {
    from(icons)
    into("icons")
}

val cloneDistribution = tasks.register<Sync>("cloneDistribution") {
    from(languageServers)

    into("bin")
}

val cloneGrammars = tasks.register<Sync>("cloneGrammars") {
    from(grammars)

    into("syntaxes")
}

val cloneLanguageConfiguration = tasks.register<Sync>("cloneLanguageConfiguration") {
    from(languageConfiguration)

    into("language")
}

val cloneLicense = tasks.register("cloneLicense") {
    val source = isolated.rootProject.projectDirectory.file("LICENSE")
    val target = layout.projectDirectory.file("LICENSE")
    inputs.file(source).withPathSensitivity(PathSensitivity.NONE)
    outputs.file(target)
    outputs.cacheIf {
        true
    }
    doLast {
        source.asFile.copyTo(target.asFile, overwrite = true)
    }
}

fun PnpmTask.configureSharedInputs() {
    inputs.file(layout.projectDirectory.file("esbuild.mjs")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(editorCommon).withPathSensitivity(PathSensitivity.RELATIVE)
}

registerPnpmCheck {
    configureSharedInputs()
}

val vsixFile = layout.buildDirectory.file("semantifyr-$extensionVersion.vsix")

val bundleExtension = tasks.register<PnpmTask>("bundleExtension") {
    group = LifecycleBasePlugin.BUILD_GROUP

    readsPackage()
    configureSharedInputs()
    inputs.files(cloneDistribution).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneGrammars).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneLanguageConfiguration).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneIcons).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(layout.projectDirectory.file("README.md")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(layout.projectDirectory.file("CHANGELOG.md")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneLicense).withPathSensitivity(PathSensitivity.RELATIVE)

    pnpmCommand = listOf("run", "bundle", "--", extensionVersion, "--no-git-tag-version", "--no-update-package-json")

    outputs.file(vsixFile)
    outputs.cacheIf {
        true
    }
}

tasks.register<PnpmTask>("endToEndTest") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP

    readsPackage()
    configureSharedInputs()
    inputs.files(bundleExtension).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(isolated.rootProject.projectDirectory.file("oxsts-test-models/smoke/smoke.semantifyr")).withPathSensitivity(PathSensitivity.RELATIVE)
    withDirectoryOnPath(artifactsOf("theta-xsts-cli", ":theta-executor"))
    usesService(backendRunService())

    pnpmCommand = listOf("run", "test:end-to-end")
    environment.put(
        "SEMANTIFYR_VSIX",
        vsixFile.map {
            it.asFile.absolutePath
        },
    )
}

tasks.register("pack") {
    group = LifecycleBasePlugin.BUILD_GROUP
    dependsOn(bundleExtension)
}

tasks.register("continuousIntegration") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    dependsOn(tasks.named("endToEndTest"))
}

tasks.named<Delete>("clean") {
    delete(
        "dist",
        "icons",
        "bin",
        "syntaxes",
        "language",
        "LICENSE",
    )
}

configurations.consumable("vscodeExtensionElements") {
    attributes(semantifyrArtifact("vscode-extension"))
    outgoing.artifact(vsixFile) {
        builtBy(bundleExtension)
    }
}
