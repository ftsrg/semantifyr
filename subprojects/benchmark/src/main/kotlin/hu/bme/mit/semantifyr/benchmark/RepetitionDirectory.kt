/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.time.Duration

class RepetitionDirectory(
    val path: Path,
) {
    private val callsFile = path.resolve("calls.json")

    private val failureFile = path.resolve("failure.json")

    fun <R> writeCalls(calls: List<Call<R>>, resultSerializer: KSerializer<R>) {
        writeAtomically(callsFile, benchmarkJson.encodeToString(ListSerializer(Call.serializer(resultSerializer)), calls))
    }

    fun writeFailure(failure: Failure) {
        writeAtomically(failureFile, benchmarkJson.encodeToString(Failure.serializer(), failure))
    }

    fun <R> read(
        resultSerializer: KSerializer<R>,
        hostState: HostState,
        timeLimit: Duration?,
        jvm: ProcessObservation,
    ): Measured<R> {
        val calls = if (callsFile.exists()) {
            benchmarkJson.decodeFromString(ListSerializer(Call.serializer(resultSerializer)), callsFile.readText())
        } else {
            emptyList()
        }
        val failure = if (failureFile.exists()) {
            benchmarkJson.decodeFromString(Failure.serializer(), failureFile.readText())
        } else {
            null
        }
        return Measured(hostState, timeLimit, jvm, calls, failure)
    }
}
