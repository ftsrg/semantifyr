/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.testing

import hu.bme.mit.semantifyr.corpuscheck.CaseManifest
import hu.bme.mit.semantifyr.corpuscheck.ManifestCase
import hu.bme.mit.semantifyr.corpuscheck.ManifestModel
import hu.bme.mit.semantifyr.frontends.sysml.SysMLv2Variant
import java.nio.file.Path

data class CorpusEntry(
    val directory: Path,
    val model: ManifestModel,
    val case: ManifestCase,
    val variant: SysMLv2Variant,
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
            val variant = model.variant?.let {
                SysMLv2Variant.valueOf(it)
            } ?: SysMLv2Variant.Default
            model.cases.map {
                CorpusEntry(directory, model, it, variant)
            }
        }
    }
}
