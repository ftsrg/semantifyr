/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import hu.bme.mit.semantifyr.backend.SoundnessDirection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.junit.jupiter.api.Test
import java.io.File

class PortfoliosTest {

    @Test
    fun `every portfolio lists its legs`() {
        for (portfolio in Portfolios.all) {
            assertThat(portfolio.legs).describedAs(portfolio.id).isNotEmpty
        }
    }

    @Test
    fun `a single-backend portfolio lists its configuration as its leg`() {
        assertThat(Portfolios.UppaalDefault.legs).extracting(
            {
                it.id
            },
            {
                it.config.soundness
            },
        ).containsExactly(
            tuple("uppaal:default", SoundnessDirection.UnderApproximating),
        )
    }

    @Test
    fun `the VS Code portfolio setting lists the portfolios with their shown names`() {
        val manifest = Json.parseToJsonElement(File(System.getProperty("semantifyr.vscodeManifest")).readText()).jsonObject
        val setting = manifest.getValue("contributes").jsonObject
            .getValue("configuration").jsonObject
            .getValue("properties").jsonObject
            .getValue("semantifyr.portfolio").jsonObject

        assertThat(
            setting.getValue("enum").jsonArray.map {
                it.jsonPrimitive.content
            },
        ).isEqualTo(
            Portfolios.all.map {
                it.id
            },
        )
        assertThat(
            setting.getValue("enumItemLabels").jsonArray.map {
                it.jsonPrimitive.content
            },
        ).isEqualTo(
            Portfolios.all.map {
                it.displayName
            },
        )
    }
}
