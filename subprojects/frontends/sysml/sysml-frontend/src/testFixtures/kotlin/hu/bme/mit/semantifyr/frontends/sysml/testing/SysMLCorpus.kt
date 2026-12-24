/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.testing

import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.discovery.ManifestCase
import hu.bme.mit.semantifyr.verifier.discovery.ManifestModel
import java.nio.file.Path

data class CorpusEntry(
    val directory: Path,
    val model: ManifestModel,
    val case: ManifestCase,
) {
    val modelPath: Path
        get() {
            return directory.resolve(model.file)
        }

    override fun toString(): String {
        return "${model.file} - ${case.name}"
    }
}

object SysMLCorpus {
    fun entries(directory: Path): List<CorpusEntry> {
        return CaseManifest.load(directory).models.flatMap { model ->
            model.cases.map {
                CorpusEntry(directory, model, it)
            }
        }
    }
}
