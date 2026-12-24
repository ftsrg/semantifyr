/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.semantifyrArtifact

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.sonarqube)
    `jacoco-report-aggregation`
    id("hu.bme.mit.semantifyr.nodejs")
}

dependencies {
    jacocoAggregation(project(":corpus-check"))
    jacocoAggregation(project(":gamma-cli"))
    jacocoAggregation(project(":metamodel-builder"))
    jacocoAggregation(project(":semantifyr-cli"))
    jacocoAggregation(project(":semantifyr-live-backend"))
    jacocoAggregation(project(":sysml-benchmark"))
    jacocoAggregation(project(":sysml-cli"))
    jacocoAggregation(project(":website"))
}

val suiteReportTasks = listOf(
    "test",
    "adapterTest",
    "semanticTest",
    "integrationTest",
    "endToEndTest",
).map { suite ->
    reporting.reports.register<JacocoCoverageReport>("${suite}CoverageReport") {
        testSuiteName = suite
    }.flatMap {
        it.reportTask
    }
}

tasks.named("sonar") {
    dependsOn(suiteReportTasks)
}

val ignoredSonarRules = listOf(
    "kotlin:S6626",
    "kotlin:S6517",
    "kotlin:S6524",
    "java:S5976",
    "java:S119",
    "java:S6213",
    "java:S125",
    "kotlin:S125",
    "java:S1068",
    "java:S1134",
    "java:S1135",
    "kotlin:S1134",
    "kotlin:S1135",
)

sonar {
    properties {
        property(
            "sonar.issue.ignore.multicriteria",
            ignoredSonarRules.indices.joinToString(",") {
                "rule$it"
            },
        )
        ignoredSonarRules.forEachIndexed { index, ruleKey ->
            property("sonar.issue.ignore.multicriteria.rule$index.ruleKey", ruleKey)
            property("sonar.issue.ignore.multicriteria.rule$index.resourceKey", "**/*")
        }
        property(
            "sonar.coverage.jacoco.xmlReportPaths",
            suiteReportTasks.map {
                it.get().reports.xml.outputLocation.get().asFile
            },
        )
        property(
            "sonar.exclusions",
            listOf(
                "**/generated/**",
                "**/xtext-gen/**",
                "**/emf-gen/**",
            ),
        )
        // it runs only on Windows, and coverage is measured on Linux
        property("sonar.coverage.exclusions", "**/WindowsJobProcess.kt")
        property("sonar.projectKey", "ftsrg_semantifyr")
        property("sonar.organization", "ftsrg-github")
        property("sonar.projectName", "Semantifyr")
    }
}

val workspaceManifests = providers.fileContents(layout.projectDirectory.file("pnpm-workspace.yaml")).asText.map { workspace ->
    Regex("""^\s*-\s*(\S+)\s*$""", RegexOption.MULTILINE).findAll(workspace).map {
        "${it.groupValues[1]}/package.json"
    }.toList()
}

tasks.pnpmInstall {
    inputs.file(layout.projectDirectory.file("pnpm-workspace.yaml")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(workspaceManifests).withPathSensitivity(PathSensitivity.RELATIVE)
}

configurations.consumable("pnpmWorkspaceElements") {
    attributes(semantifyrArtifact("pnpm-workspace"))
    outgoing.artifact(layout.projectDirectory.file("node_modules/.modules.yaml")) {
        builtBy(tasks.pnpmInstall)
    }
}

spotless {
    kotlin {
        target(
            fileTree("build-logic/src") {
                include("**/*.kt")
            },
        )
        ktlint(libs.versions.ktlint.get())
    }

    kotlinGradle {
        target(
            fileTree(".") {
                include("*.gradle.kts")
            },
            fileTree("build-logic") {
                include("*.gradle.kts")
            },
            fileTree("build-logic/src") {
                include("**/*.gradle.kts")
            },
        )
    }
}
