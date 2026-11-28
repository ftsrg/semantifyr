/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.metamodel

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GenerateModelTest {
    @TempDir
    lateinit var temporaryDirectory: File

    @Test
    fun `writes the ecore and the genmodel, and replaces the sources with the package's generated code`() {
        val sourceDirectory = temporaryDirectory.resolve("emf-gen")
        val modelDirectory = temporaryDirectory.resolve("model")
        val stale = sourceDirectory.resolve("Stale.java")
        stale.parentFile.mkdirs()
        stale.writeText("class Stale {}")
        modelDirectory.mkdirs()

        generateModel(Shapes, sourceDirectory, modelDirectory)

        assertThat(modelDirectory.resolve("shapes.ecore")).content().contains("name=\"Circle\"")
        assertThat(modelDirectory.resolve("shapes.genmodel")).exists()
        assertThat(stale).doesNotExist()
        assertThat(sourceDirectory.resolve("org/example/shapes/Circle.java")).content().contains("interface Circle extends Shape")
        assertThat(sourceDirectory.resolve("org/example/shapes/impl/CircleImpl.java")).exists()
    }
}
