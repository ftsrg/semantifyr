/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.testing

import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.discovery.ManifestCase
import hu.bme.mit.semantifyr.verifier.discovery.ManifestModel
import java.nio.file.Path
import kotlin.io.path.Path

data class GammaCorpusEntry(
    val directory: Path,
    val model: ManifestModel,
    val case: ManifestCase,
) {
    val modelPath: Path
        get() {
            return directory.resolve(model.file)
        }

    override fun toString(): String {
        return "${directory.fileName}/${model.file} - ${case.name}"
    }
}

object GammaCorpus {
    val corpus: Path = Path("..", "models", "corpus")

    val examples: Path = Path("..", "models", "examples")

    val smoke: Path = Path("..", "models", "smoke")

    val tests: Path = Path("..", "models", "tests")

    val semantics: Path = Path("..", "models", "semantics")

    val library: Path = Path("..", "models", "libraries", "default")

    fun load(directory: Path): List<GammaCorpusEntry> {
        return CaseManifest.load(directory).models.flatMap { model ->
            model.cases.map {
                GammaCorpusEntry(directory, model, it)
            }
        }
    }
}
