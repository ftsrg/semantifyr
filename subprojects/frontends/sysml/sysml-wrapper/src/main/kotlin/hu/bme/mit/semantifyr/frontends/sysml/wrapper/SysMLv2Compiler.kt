/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.wrapper

import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.utils.files.ClasspathBundle
import hu.bme.mit.semantifyr.utils.files.moveIntoPlace
import hu.bme.mit.semantifyr.utils.hash.sha256Hex
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText

// the transformation writes its name map beside the OXSTS, which the trace generator reads
fun nameMapPath(oxstsPath: Path): Path {
    return oxstsPath.resolveSibling("${oxstsPath.nameWithoutExtension}.names.json")
}

class SysMLv2Compiler(
    private val cacheDirectory: Path = Path.of(System.getProperty("user.home"), ".semantifyr", "sysml-cache"),
) {

    private val logger by loggerFactory()

    private val bundleDirectory: Path by lazy {
        extractBundle()
    }
    private val cliPath: Path by lazy {
        bundleDirectory.resolve("cli.cjs")
    }
    private val sysmlLibraryPath: Path by lazy {
        bundleDirectory.resolve("sysml.library")
    }

    fun compile(
        sourcePath: Path,
        workspace: Path,
        outputPath: Path,
    ): Path {
        require(Files.isRegularFile(sourcePath)) {
            "SysML v2 source does not exist or is not a regular file: $sourcePath"
        }
        require(Files.isDirectory(workspace)) {
            "SysML v2 workspace does not exist or is not a directory: $workspace"
        }
        require(sourcePath.toAbsolutePath().normalize().startsWith(workspace.toAbsolutePath().normalize())) {
            "SysML v2 source '$sourcePath' is not in its workspace '$workspace'"
        }

        val entry = cacheEntry(sourcePath, workspace, outputPath.extension)
        if (Files.isRegularFile(entry)) {
            logger.info { "Reusing the cached Semantifyr model '$entry' for SysMLv2 source '$sourcePath'" }
        } else {
            compileIntoCache(sourcePath, workspace, entry)
        }

        Files.createDirectories(outputPath.toAbsolutePath().parent)
        copyAtomically(nameMapPath(entry), nameMapPath(outputPath))
        copyAtomically(entry, outputPath)
        logger.debug { "Copied the cached Semantifyr model '$entry' and its name map to '$outputPath'" }
        return outputPath
    }

    private fun copyAtomically(source: Path, target: Path) {
        val temporary = target.resolveSibling(".tmp-${UUID.randomUUID()}")
        try {
            Files.copy(source, temporary)
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            deleteTemporary(temporary)
        }
    }

    // the CLI builds every SysML and KerML file under the workspace
    private fun cacheEntry(
        sourcePath: Path,
        workspace: Path,
        fileExtension: String,
    ): Path {
        val root = workspace.toAbsolutePath().normalize()
        val files = Files.walk(root).use { walk ->
            walk.filter {
                Files.isRegularFile(it) && it.extension in WORKSPACE_EXTENSIONS
            }.toList().associate {
                root.relativize(it).invariantSeparatorsPathString to Files.readAllBytes(it)
            }
        }
        val source = root.relativize(sourcePath.toAbsolutePath().normalize()).invariantSeparatorsPathString
        return cacheDirectory
            .resolve(bundleDirectory.fileName.toString())
            .resolve(sha256Hex(files))
            .resolve("$source.$fileExtension")
    }

    fun trace(
        sourcePath: Path,
        workspace: Path,
        reportPath: Path,
        nameMapPath: Path,
        outputPath: Path,
    ): Path {
        require(Files.isRegularFile(sourcePath)) {
            "SysMLv2 source does not exist or is not a regular file: $sourcePath"
        }
        for (input in listOf(reportPath, nameMapPath)) {
            require(Files.isRegularFile(input)) {
                "Trace input does not exist or is not a regular file: $input"
            }
        }

        logger.info { "Generating the SysMLv2 trace of '$reportPath' via bundled CLI '$cliPath'" }

        Files.createDirectories(outputPath.toAbsolutePath().parent)
        val temporary = outputPath.resolveSibling(".tmp-${UUID.randomUUID()}.sysml")
        try {
            runCli(
                "SysMLv2 trace generation of '$reportPath'",
                "trace",
                sourcePath.toString(),
                sysmlLibraryPath.toString(),
                reportPath.toString(),
                nameMapPath.toString(),
                "--workspace",
                workspace.toString(),
                "-o",
                temporary.toString(),
            )
            Files.move(temporary, outputPath, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            deleteTemporary(temporary)
        }
        return outputPath
    }

    fun elements(
        nameMapPath: Path,
        names: List<String>,
    ): List<SysMLElement?> {
        require(Files.isRegularFile(nameMapPath)) {
            "Name map does not exist or is not a regular file: $nameMapPath"
        }
        if (names.isEmpty()) {
            return emptyList()
        }

        val temporary = Files.createTempFile("sysml-elements", ".json")
        try {
            runCli(
                "SysMLv2 element lookup in '$nameMapPath'",
                "elements",
                nameMapPath.toString(),
                *names.toTypedArray(),
                "-o",
                temporary.toString(),
            )
            return Json.decodeFromString(temporary.readText())
        } finally {
            deleteTemporary(temporary)
        }
    }

    private fun compileIntoCache(
        sourcePath: Path,
        workspace: Path,
        entry: Path,
    ) {
        logger.info { "Compiling SysMLv2 source '$sourcePath' in workspace '$workspace' via bundled CLI '$cliPath'" }

        Files.createDirectories(entry.parent)
        val temporary = entry.resolveSibling(".tmp-${UUID.randomUUID()}.${entry.extension}")
        try {
            runCli(
                "SysML v2 compilation of '$sourcePath'",
                "compile",
                sourcePath.toString(),
                sysmlLibraryPath.toString(),
                "--workspace",
                workspace.toString(),
                "-o",
                temporary.toString(),
            )
            moveIntoPlace(nameMapPath(temporary), nameMapPath(entry))
            moveIntoPlace(temporary, entry)
        } finally {
            deleteTemporary(temporary)
            deleteTemporary(nameMapPath(temporary))
        }
    }

    private fun deleteTemporary(path: Path) {
        try {
            Files.deleteIfExists(path)
        } catch (exception: IOException) {
            logger.debug(exception) { "Could not delete the temporary file '$path'" }
        }
    }

    private fun runCli(description: String, vararg arguments: String) {
        val builder = ProcessBuilder(listOf("node", cliPath.toString()) + arguments).redirectErrorStream(true)

        val process = try {
            builder.start()
        } catch (exception: IOException) {
            throw IllegalStateException(
                "Failed to launch the SysML v2 command line ($cliPath). Ensure `node` is installed and on PATH.",
                exception,
            )
        }

        val cliOutput = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        check(exitCode == 0) {
            "$description failed with exit code $exitCode:\n$cliOutput"
        }
    }

    private fun extractBundle(): Path {
        val bundle = ClasspathBundle(SysMLv2Compiler::class.java.classLoader, BUNDLE_PREFIX) { true }
        val target = bundle.extractTo(Path.of(System.getProperty("user.home"), ".semantifyr", "sysml-cli"))
        check(Files.isRegularFile(target.resolve("cli.cjs"))) {
            "Bundled SysML CLI not found on classpath at '$BUNDLE_PREFIX/'"
        }
        return target
    }

    companion object {
        private const val BUNDLE_PREFIX = "sysml-cli"
        private val WORKSPACE_EXTENSIONS = setOf("sysml", "kerml")
    }
}
