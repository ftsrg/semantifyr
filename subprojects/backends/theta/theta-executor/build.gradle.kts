/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.gradle.javaRuntimeLibrary
import hu.bme.mit.semantifyr.gradle.semantifyrArtifact
import hu.bme.mit.semantifyr.gradle.withDirectoryOnPath

plugins {
    id("hu.bme.mit.semantifyr.executor")
    kotlin("jvm")
}

val operatingSystemName = System.getProperty("os.name").lowercase()
val currentOperatingSystem = when {
    operatingSystemName.contains("win") -> "windows"
    operatingSystemName.contains("mac") -> "osx"
    else -> "linux"
}
val currentArchitecture = when (System.getProperty("os.arch")) {
    "aarch64" -> "arm64"
    else -> "x64"
}
val nativeExtension = when (currentOperatingSystem) {
    "windows" -> "dll"
    "osx" -> "dylib"
    else -> "so"
}
val z3NativeArchive = when (currentOperatingSystem) {
    "windows" if currentArchitecture == "arm64" -> "arm64-win.zip"
    "windows" -> "win-x64.jar"
    "osx" if currentArchitecture == "arm64" -> "osx-arm64.jar"
    "osx" -> "x64-osx-13.3.zip"
    "linux" if currentArchitecture == "arm64" -> "arm64-glibc-2.38.zip"
    else -> "linux-x64.jar"
}

val thetaCli = configurations.dependencyScope("thetaCli")
val thetaCliFiles = configurations.resolvable("thetaCliFiles") {
    extendsFrom(thetaCli.get())
    isTransitive = false
    attributes(javaRuntimeLibrary())
}

val thetaNativeLibraries = configurations.dependencyScope("thetaNativeLibraries")
val thetaNativeLibraryFiles = configurations.resolvable("thetaNativeLibraryFiles") {
    extendsFrom(thetaNativeLibraries.get())
    isTransitive = false
    attributes(javaRuntimeLibrary())
}

val thetaZ3NativeArchives = configurations.dependencyScope("thetaZ3NativeArchives")
val thetaZ3NativeArchiveFiles = configurations.resolvable("thetaZ3NativeArchiveFiles") {
    extendsFrom(thetaZ3NativeArchives.get())
    isTransitive = false
    attributes(javaRuntimeLibrary())
}

val thetaZ3LegacyLibraries = configurations.dependencyScope("thetaZ3LegacyLibraries")
val thetaZ3LegacyLibraryFiles = configurations.resolvable("thetaZ3LegacyLibraryFiles") {
    extendsFrom(thetaZ3LegacyLibraries.get())
    isTransitive = false
    attributes(javaRuntimeLibrary())
}

dependencies {
    api(project(":executor"))

    implementation(project(":logging"))

    thetaCli(
        variantOf(libs.theta.xsts.cli) {
            artifactType("jar")
        },
    )

    // Z3 publishes the natives of its Java API in archives of its GitHub release only
    thetaZ3NativeArchives(
        variantOf(libs.z3) {
            classifier(z3NativeArchive.substringBeforeLast('.'))
            artifactType(z3NativeArchive.substringAfterLast('.'))
        },
    )

    when (currentOperatingSystem) {
        "linux" if currentArchitecture == "x64" -> {
            thetaNativeLibraries(
                variantOf(libs.javasmt.mathsat) {
                    classifier("libmathsat5j-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.cvc5) {
                    classifier("libcvc5jni-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.bitwuzla) {
                    classifier("libbitwuzlaj-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.opensmt) {
                    classifier("libopensmtj-x64")
                    artifactType(nativeExtension)
                },
            )
        }
        "windows" if currentArchitecture == "x64" -> {
            thetaNativeLibraries(
                variantOf(libs.javasmt.mathsat) {
                    classifier("mathsat5j-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.mathsat) {
                    classifier("mathsat-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.mathsat) {
                    classifier("gmp-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.cvc5) {
                    classifier("libcvc5jni-x64")
                    artifactType(nativeExtension)
                },
            )
            thetaNativeLibraries(
                variantOf(libs.javasmt.bitwuzla) {
                    classifier("libbitwuzlaj-x64")
                    artifactType(nativeExtension)
                },
            )
        }
    }

    // Theta's Z3 4.5.0 fork, whose renamed symbols let it load beside the current Z3
    thetaZ3LegacyLibraries(
        variantOf(libs.theta.libz3legacy) {
            artifactType(nativeExtension)
        },
    )
    thetaZ3LegacyLibraries(
        variantOf(libs.theta.libz3javalegacy) {
            artifactType(nativeExtension)
        },
    )
}

val writeThetaProperties = tasks.register<WriteProperties>("writeThetaProperties") {
    destinationFile = layout.buildDirectory.file("generated/theta/theta.properties")
    property(
        "image",
        libs.versions.theta.image.zip(libs.versions.theta.asProvider()) { image, version ->
            "$image:$version"
        },
    )
    outputs.cacheIf {
        true
    }
}

tasks.processResources {
    from(writeThetaProperties)
}

val scriptsDirectory = layout.projectDirectory.dir("scripts")

tasks.test {
    inputs.dir(scriptsDirectory).withPathSensitivity(PathSensitivity.RELATIVE)
}

val thetaXstsCliDirectory = layout.buildDirectory.dir("theta-xsts-cli")

interface ArchiveAccess {
    @get:Inject
    val operations: ArchiveOperations
}

val prepareThetaXstsCli = tasks.register<Sync>("prepareThetaXstsCli") {
    val archives = objects.newInstance<ArchiveAccess>().operations

    from(thetaNativeLibraryFiles) {
        into("lib")
        val architecture = currentArchitecture
        rename {
            val extension = it.substringAfterLast('.')
            val base = it.substringBeforeLast('.').substringBeforeLast("-$architecture")
            "${base.substringAfterLast('-')}.$extension"
        }
    }

    val z3NativeArchives = thetaZ3NativeArchiveFiles.flatMap {
        it.elements
    }.map { locations ->
        locations.map {
            archives.zipTree(it)
        }
    }
    from(z3NativeArchives) {
        into("lib")
        include("**/libz3.$nativeExtension", "**/libz3java.$nativeExtension", "**/z3java.$nativeExtension")
        exclude("**/python/**")
        includeEmptyDirs = false
        // the Windows archives name the Java API's library without the prefix Theta's loader looks for
        eachFile {
            val libraryName = when {
                name.startsWith("lib") -> name
                else -> "lib$name"
            }
            path = "lib/$libraryName"
        }
    }

    from(thetaZ3LegacyLibraryFiles) {
        into("lib")
        rename {
            val extension = it.substringAfterLast('.')
            "${it.substringBeforeLast('.').substringBeforeLast('-')}.$extension"
        }
    }

    from(thetaCliFiles) {
        into("jars")
        rename {
            "theta-xsts-cli.jar"
        }
    }

    from(scriptsDirectory)

    into(thetaXstsCliDirectory)
}

tasks.named<Test>("adapterTest") {
    withDirectoryOnPath(files(prepareThetaXstsCli))
}

configurations.consumable("thetaXstsCliElements") {
    attributes(semantifyrArtifact("theta-xsts-cli"))
    outgoing.artifact(thetaXstsCliDirectory) {
        builtBy(prepareThetaXstsCli)
    }
}
