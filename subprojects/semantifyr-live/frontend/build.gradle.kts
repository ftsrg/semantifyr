/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import com.github.gradle.node.pnpm.task.PnpmTask
import com.github.gradle.node.variant.VariantComputer
import hu.bme.mit.semantifyr.gradle.artifactsOf
import hu.bme.mit.semantifyr.gradle.commitHash
import hu.bme.mit.semantifyr.gradle.prependToPath
import hu.bme.mit.semantifyr.gradle.readsPackage
import hu.bme.mit.semantifyr.gradle.registerPnpmCheck
import hu.bme.mit.semantifyr.gradle.semantifyrArtifact
import org.apache.tools.ant.taskdefs.condition.Os

plugins {
    id("hu.bme.mit.semantifyr.nodejs")
}

val editorCommon = artifactsOf("npm-package", ":semantifyr-editor-common")
val gammaCli = artifactsOf("application-distribution", ":gamma-cli")
val sysmlCli = artifactsOf("application-distribution", ":sysml-cli")
val webBranding = artifactsOf("web-branding", ":branding")
val sysmlWorker = artifactsOf("sysml-worker", ":sysml-wrapper")
val grammars = artifactsOf("textmate-grammar", ":oxsts.lang", ":gamma.lang")
val languageConfiguration = artifactsOf("language-configuration", ":oxsts.lang")

val importedDirectory = layout.buildDirectory.dir("imported").get()
val importedSnippetsDirectory = importedDirectory.dir("snippets")
val importedLanguageDirectory = importedDirectory.dir("language")
val publicDirectory = importedDirectory.dir("public")

val gammaExamplesDirectory = isolated.rootProject.projectDirectory.dir("subprojects/frontends/gamma/models/examples")
val gammaExamples = fileTree(gammaExamplesDirectory) {
    include("*.gamma")
}
val sysmlExamplesDirectory = isolated.rootProject.projectDirectory.dir("subprojects/frontends/sysml/models/examples")
val sysmlExamples = fileTree(sysmlExamplesDirectory) {
    include("*.sysml")
}
val oxstsExamplesDirectory = isolated.rootProject.projectDirectory.dir("subprojects/website/models/examples")
val oxstsExamples = fileTree(oxstsExamplesDirectory) {
    include("*.semantifyr")
    include("manifest.json")
}

val compiledExamplesDirectory = layout.buildDirectory.dir("compiled-examples").get()

fun compileExamples(
    language: String,
    examples: FileCollection,
    distribution: FileCollection,
    vararg workspacePatterns: String,
    configuration: Exec.() -> Unit = {},
): FileCollection {
    val root = isolated.rootProject.projectDirectory
    val taskLanguage = language.replaceFirstChar {
        it.uppercase()
    }
    val windows = Os.isFamily(Os.FAMILY_WINDOWS)
    val startScripts = distribution.asFileTree.matching {
        include("*/bin/*")
    }
    val compiles = examples.files.sorted().map { example ->
        val name = example.nameWithoutExtension
        val targetDirectory = compiledExamplesDirectory.dir("$language/$name")
        val targetFile = targetDirectory.file("$name.semantifyr")
        tasks.register<Exec>("compile${taskLanguage}Example_$name") {
            inputs.files(
                fileTree(example.parentFile) {
                    include(*workspacePatterns)
                },
            ).withPathSensitivity(PathSensitivity.RELATIVE)
            inputs.files(startScripts).withPathSensitivity(PathSensitivity.RELATIVE)
            inputs.files(
                distribution.asFileTree.matching {
                    include("*/lib/*.jar")
                },
            ).withNormalizer(ClasspathNormalizer::class.java)
            outputs.dir(targetDirectory)
            outputs.cacheIf {
                true
            }
            workingDir = root.asFile
            args("compile", example.relativeTo(root.asFile).invariantSeparatorsPath, "-o", targetFile.asFile.relativeTo(root.asFile).invariantSeparatorsPath)
            doFirst {
                executable = startScripts.files.single {
                    (it.extension == "bat") == windows
                }.absolutePath
            }
            configuration()
        }
    }
    return files(compiles).asFileTree.matching {
        include("*.semantifyr")
    }
}

fun Exec.runsWithNode() {
    val nodeBinDirectory = VariantComputer().computeNodeBinDir(node.resolvedNodeDir, node.resolvedPlatform)
    dependsOn(tasks.nodeSetup)
    inputs.property("nodeVersion", node.version)
    doFirst {
        prependToPath(nodeBinDirectory.get().asFile)
    }
}

val gammaCompiledExamples = compileExamples("gamma", gammaExamples, gammaCli, "*.gamma", "*.gcd")

val sysmlCompiledExamples = compileExamples("sysml", sysmlExamples, sysmlCli, "**/*.sysml", "**/*.kerml") {
    runsWithNode()
}

val cloneGammaExamples = tasks.register<Sync>("cloneGammaExamples") {
    from(gammaExamples)
    from(gammaExamplesDirectory) {
        include("manifest.json")
    }
    from(gammaCompiledExamples)
    into(importedSnippetsDirectory.dir("gamma"))
}

val cloneSysmlExamples = tasks.register<Sync>("cloneSysmlExamples") {
    from(sysmlExamples)
    from(sysmlExamplesDirectory) {
        include("manifest.json")
    }
    from(sysmlCompiledExamples)
    into(importedSnippetsDirectory.dir("sysml"))
}

val cloneOxstsExamples = tasks.register<Sync>("cloneOxstsExamples") {
    from(oxstsExamples)
    into(importedSnippetsDirectory.dir("oxsts"))
}

val cloneLanguageAssets = tasks.register<Sync>("cloneLanguageAssets") {
    from(languageConfiguration)
    from(grammars) {
        into("syntaxes")
    }
    from(sysmlWorker) {
        include("sysml.tmLanguage.json")
        into("syntaxes")
    }
    into(importedLanguageDirectory)
}

val cloneSysmlWorker = tasks.register<Sync>("cloneSysmlWorker") {
    from(sysmlWorker)
    into(layout.buildDirectory.dir("sysml-worker"))
}

val cloneBrandingAssets = tasks.register<Sync>("cloneBrandingAssets") {
    from(webBranding)
    into(publicDirectory)
}

fun PnpmTask.configureSharedInputs() {
    inputs.files(editorCommon).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneGammaExamples).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneSysmlExamples).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneOxstsExamples).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneLanguageAssets).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(cloneBrandingAssets).withPathSensitivity(PathSensitivity.RELATIVE)
}

fun PnpmTask.passesVersionAndCommit() {
    environment.put("SEMANTIFYR_VERSION", project.version.toString())
    environment.put("SEMANTIFYR_COMMIT", commitHash())
}

val pnpmAssemble = tasks.register<PnpmTask>("pnpmAssemble") {
    group = LifecycleBasePlugin.BUILD_GROUP

    readsPackage()
    configureSharedInputs()
    inputs.file(layout.projectDirectory.file("vite.config.ts")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(layout.projectDirectory.file("index.html")).withPathSensitivity(PathSensitivity.RELATIVE)
    passesVersionAndCommit()

    pnpmCommand = listOf("run", "assemble")
    outputs.dir(layout.projectDirectory.dir("dist"))
    outputs.cacheIf {
        true
    }
}

configurations.consumable("webDistributionElements") {
    attributes(semantifyrArtifact("web-distribution"))
    outgoing.artifact(layout.projectDirectory.dir("dist")) {
        builtBy(pnpmAssemble)
    }
}

configurations.consumable("servedExampleManifestsElements") {
    attributes(semantifyrArtifact("served-example-manifests"))
    listOf(
        gammaExamplesDirectory,
        sysmlExamplesDirectory,
        oxstsExamplesDirectory,
    ).forEach {
        outgoing.artifact(it.file("manifest.json"))
    }
}

registerPnpmCheck {
    configureSharedInputs()
    inputs.file(layout.projectDirectory.file("index.html")).withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.register<PnpmTask>("integrationTest") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP

    readsPackage()
    configureSharedInputs()
    inputs.file(layout.projectDirectory.file("vite.config.ts")).withPathSensitivity(PathSensitivity.RELATIVE)

    pnpmCommand = listOf("run", "test:integration")

    outputs.file(layout.buildDirectory.file("test-results/integration.xml"))
    outputs.cacheIf {
        true
    }
}

listOf(
    "chromium",
    "firefox",
    "webkit",
).forEach { browser ->
    val taskSuffix = browser.replaceFirstChar {
        it.uppercase()
    }

    tasks.register<PnpmTask>("uiTest$taskSuffix") {
        group = LifecycleBasePlugin.VERIFICATION_GROUP

        readsPackage()
        configureSharedInputs()
        inputs.file(layout.projectDirectory.file("vitest.ui.config.ts")).withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.files(pnpmAssemble).withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.files(cloneSysmlWorker).withPathSensitivity(PathSensitivity.RELATIVE)

        val report = "build/test-results/ui-$browser.xml"
        pnpmCommand = listOf("run", "ui", "--", "--reporter=default", "--reporter=junit", "--outputFile.junit=$report")
        environment.put("TEST_BROWSER", browser)

        outputs.file(layout.projectDirectory.file(report))
        outputs.cacheIf {
            true
        }
    }
}

tasks.register<PnpmTask>("runDev") {
    group = ApplicationPlugin.APPLICATION_GROUP

    readsPackage()
    configureSharedInputs()
    inputs.file(layout.projectDirectory.file("vite.config.ts")).withPathSensitivity(PathSensitivity.RELATIVE)
    passesVersionAndCommit()

    pnpmCommand = listOf("run", "dev")
}

tasks.register("pack") {
    group = LifecycleBasePlugin.BUILD_GROUP
    dependsOn(pnpmAssemble)
}

tasks.register("continuousIntegration") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    dependsOn(tasks.named("integrationTest"))
}

tasks.named<Delete>("clean") {
    delete("dist")
}
