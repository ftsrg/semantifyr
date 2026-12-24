/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import java.io.File
import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.invoke.MethodHandle
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

// a job also holds descendants whose parent has exited, which a walk of the process tree misses
class WindowsJobProcess(command: List<String>, configure: ProcessBuilder.() -> Unit) : ContainedProcess {

    override val process: Process = start(command, configure)

    private val job = createJobObject.invokeWithArguments(MemorySegment.NULL, MemorySegment.NULL) as MemorySegment

    private var destroyed = false

    init {
        try {
            containProcess()
            process.outputWriter().apply {
                write("yes\r\n")
                flush()
            }
        } catch (exception: Exception) {
            process.destroyForcibly()
            closeHandle.invokeWithArguments(job)
            throw exception
        }
    }

    private fun containProcess() {
        check(job != MemorySegment.NULL) {
            "CreateJobObjectW failed"
        }
        Arena.ofConfined().use {
            val limits = it.allocate(EXTENDED_LIMIT_INFORMATION_SIZE)
            limits.set(JAVA_INT, LIMIT_FLAGS_OFFSET, KILL_ON_JOB_CLOSE)
            check(setInformationJobObject.invokeWithArguments(job, EXTENDED_LIMIT_INFORMATION, limits, EXTENDED_LIMIT_INFORMATION_SIZE.toInt()) != 0) {
                "SetInformationJobObject failed"
            }
        }
        val processHandle = openProcess.invokeWithArguments(PROCESS_SET_QUOTA or PROCESS_TERMINATE, 0, process.pid().toInt()) as MemorySegment
        check(processHandle != MemorySegment.NULL) {
            "OpenProcess failed"
        }
        try {
            check(assignProcessToJobObject.invokeWithArguments(job, processHandle) != 0) {
                "AssignProcessToJobObject failed"
            }
        } finally {
            closeHandle.invokeWithArguments(processHandle)
        }
    }

    @Synchronized
    override fun destroy() {
        if (destroyed) {
            return
        }
        destroyed = true
        terminateJobObject.invokeWithArguments(job, 1)
        val deadline = TimeSource.Monotonic.markNow() + exitTimeout
        while (activeProcessCount() > 0 && !deadline.hasPassedNow()) {
            Thread.sleep(10)
        }
        closeHandle.invokeWithArguments(job)
    }

    private fun activeProcessCount(): Int {
        return Arena.ofConfined().use {
            val accounting = it.allocate(BASIC_ACCOUNTING_INFORMATION_SIZE)
            queryInformationJobObject.invokeWithArguments(job, BASIC_ACCOUNTING_INFORMATION, accounting, BASIC_ACCOUNTING_INFORMATION_SIZE.toInt(), MemorySegment.NULL)
            accounting.get(JAVA_INT, ACTIVE_PROCESSES_OFFSET)
        }
    }

    private companion object {
        fun start(command: List<String>, configure: ProcessBuilder.() -> Unit): Process {
            // cmd starts the command only once it reads a line, because what starts before the job is assigned escapes it
            val builder = ProcessBuilder(listOf("cmd", "/c", "set", "/p", "CONTAINED=&&") + command).apply(configure)
            val workingDirectory = builder.directory() ?: File("").absoluteFile
            val program = command.first()
            if (findCommand(program, workingDirectory, System.getenv("PATH").orEmpty(), System.getenv("PATHEXT").orEmpty()) == null) {
                throw IOException("Cannot run program \"$program\": not found")
            }
            return builder.start()
        }

        const val BASIC_ACCOUNTING_INFORMATION = 1
        const val BASIC_ACCOUNTING_INFORMATION_SIZE = 48L
        const val ACTIVE_PROCESSES_OFFSET = 40L
        const val EXTENDED_LIMIT_INFORMATION = 9
        const val EXTENDED_LIMIT_INFORMATION_SIZE = 144L
        const val LIMIT_FLAGS_OFFSET = 16L
        const val KILL_ON_JOB_CLOSE = 0x2000
        const val PROCESS_SET_QUOTA = 0x0100
        const val PROCESS_TERMINATE = 0x0001

        val exitTimeout = 4.seconds

        val kernel32: SymbolLookup = SymbolLookup.libraryLookup("kernel32", Arena.global())

        fun kernel32Function(name: String, descriptor: FunctionDescriptor): MethodHandle {
            return Linker.nativeLinker().downcallHandle(kernel32.find(name).orElseThrow(), descriptor)
        }

        val createJobObject = kernel32Function("CreateJobObjectW", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
        val setInformationJobObject = kernel32Function("SetInformationJobObject", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT))
        val queryInformationJobObject = kernel32Function("QueryInformationJobObject", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS))
        val openProcess = kernel32Function("OpenProcess", FunctionDescriptor.of(ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT))
        val assignProcessToJobObject = kernel32Function("AssignProcessToJobObject", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS))
        val terminateJobObject = kernel32Function("TerminateJobObject", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT))
        val closeHandle = kernel32Function("CloseHandle", FunctionDescriptor.of(JAVA_INT, ADDRESS))
    }
}

fun findCommand(
    command: String,
    workingDirectory: File,
    path: String,
    pathExtensions: String,
): File? {
    val extensions = listOf("") + pathExtensions.split(';').filter {
        it.isNotBlank()
    }
    val directories = if (command.contains('/') || command.contains('\\')) {
        listOf(workingDirectory)
    } else {
        listOf(workingDirectory) + path.split(';').filter {
            it.isNotBlank()
        }.map {
            File(it)
        }
    }
    return directories.flatMap { directory ->
        extensions.map {
            File(directory.resolve(command).path + it)
        }
    }.firstOrNull {
        it.isFile
    }
}
