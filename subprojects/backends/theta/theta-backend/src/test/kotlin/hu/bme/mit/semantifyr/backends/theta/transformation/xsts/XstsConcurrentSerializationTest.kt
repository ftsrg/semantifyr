/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.transformation.xsts

import com.google.inject.Injector
import hu.bme.mit.semantifyr.xsts.lang.XstsStandaloneSetup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.xtext.resource.XtextResource
import org.eclipse.xtext.resource.XtextResourceSet
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream

class XstsConcurrentSerializationTest {

    private val copies = 16

    private val source = """
        type Color : { Red, Green
        }
        var counter: integer = 0
        var flag: boolean = false
        var color: Color = Color.Red
        ctrl var initialized: boolean = false
        trans {
            local var delta : integer = 2;
            choice {
                assume counter < 3;
                counter := counter + delta;
            } or {
                if ( flag ) {
                    color := Color.Green;
                } else {
                    counter := if counter > 1 then 0 else 1;
                }
            }
            for
            index${'$'}${'$'}${'$'}local0
            from 0 to 3 do {
                counter := counter + index${'$'}${'$'}${'$'}local0;
            }
        }
        init {
            havoc flag;
            initialized := true;
        }
        env {
        }
        prop { !initialized || counter < 5 && !flag
        }
    """.trimIndent()

    private fun parse(injector: Injector, name: String): XtextResource {
        val resource = injector.getInstance(XtextResourceSet::class.java).createResource(URI.createURI("$name.xsts")) as XtextResource
        resource.load(source.byteInputStream(), emptyMap<Any, Any>())
        return resource
    }

    private fun serialize(resource: XtextResource): String {
        val output = ByteArrayOutputStream()
        resource.save(output, emptyMap<Any, Any>())
        return output.toString(Charsets.UTF_8)
    }

    @Test
    suspend fun `models serialized at once on a fresh injector give the source text`() {
        val injector = XstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        val resources = (1..copies).map {
            parse(injector, "model$it")
        }

        val serialized = coroutineScope {
            resources.map {
                async(Dispatchers.Default) {
                    serialize(it)
                }
            }.awaitAll()
        }

        assertThat(serialized).allSatisfy {
            assertThat(it.trim()).isEqualTo(source)
        }
    }
}
