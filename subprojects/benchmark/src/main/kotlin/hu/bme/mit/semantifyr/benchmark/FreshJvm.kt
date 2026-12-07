/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import java.lang.reflect.ParameterizedType
import kotlin.io.path.Path
import kotlin.system.exitProcess

interface FreshJvmRun<R> {
    fun run(measurement: Measurement): R
}

object FreshJvm {
    @JvmStatic
    fun main(arguments: Array<String>) {
        val (runClassName, input, directory, runexecExecutable, runexecVersion) = arguments
        repeatInThisProcess(runClassName, input, RepetitionDirectory(Path(directory)), Runexec(runexecExecutable, runexecVersion))
        exitProcess(0)
    }

    fun repeatInThisProcess(
        runClassName: String,
        input: String,
        directory: RepetitionDirectory,
        runexec: Runexec,
    ) {
        val runClass = Class.forName(runClassName)
        val run = try {
            val constructor = runClass.constructors.single()
            constructor.newInstance(benchmarkJson.decodeFromString(serializer(constructor.genericParameterTypes.single()), input)) as FreshJvmRun<*>
        } catch (throwable: Throwable) {
            directory.writeFailure(Failure(Stage.Setup, throwable.stackTraceToString()))
            return
        }
        val resultSerializer = resultSerializer(runClass)
        val measurement = Measurement(runexec, null, directory.path)
        measurement.writeFinishedCalls = {
            directory.writeCalls(it, resultSerializer)
        }
        try {
            directory.writeCalls(measurement.calls(run.run(measurement)), resultSerializer)
        } catch (throwable: Throwable) {
            directory.writeFailure(measurement.failure(throwable))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun resultSerializer(runClass: Class<*>): KSerializer<Any?> {
        val runInterface = runClass.genericInterfaces.filterIsInstance<ParameterizedType>().single {
            it.rawType == FreshJvmRun::class.java
        }
        return serializer(runInterface.actualTypeArguments.single()) as KSerializer<Any?>
    }
}
