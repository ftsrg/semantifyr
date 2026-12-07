/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.xsts.lang.serializer;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Injector;
import hu.bme.mit.semantifyr.xsts.lang.XstsStandaloneSetup;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.eclipse.emf.common.util.URI;
import org.eclipse.xtext.resource.XtextResource;
import org.eclipse.xtext.resource.XtextResourceSet;
import org.junit.jupiter.api.Test;

public class XstsConcurrentSerializationTest {

    private static final int COPIES = 16;

    private static final String SOURCE = """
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
                index$$$local0
                from 0 to 3 do {
                    counter := counter + index$$$local0;
                }
            }
            init {
                havoc flag;
                initialized := true;
            }
            env {
            }
            prop { !initialized || counter < 5 && !flag
            }""";

    @Test
    void modelsSerializedAtOnceOnAFreshInjectorGiveTheSourceText() throws Exception {
        var injector = new XstsStandaloneSetup().createInjectorAndDoEMFRegistration();
        var resources = IntStream.rangeClosed(1, COPIES)
                .mapToObj(index -> {
                    return parse(injector, "model" + index);
                })
                .toList();

        try (var executor = Executors.newFixedThreadPool(COPIES)) {
            var serializations = executor.invokeAll(resources.stream()
                    .map(resource -> {
                        return (Callable<String>) () -> {
                            return serialize(resource);
                        };
                    })
                    .toList());
            for (Future<String> serialization : serializations) {
                assertThat(serialization.get().trim()).isEqualTo(SOURCE);
            }
        }
    }

    private static XtextResource parse(Injector injector, String name) {
        var resource = (XtextResource) injector.getInstance(XtextResourceSet.class)
                .createResource(URI.createURI(name + ".xsts"));
        try {
            resource.load(new ByteArrayInputStream(SOURCE.getBytes(StandardCharsets.UTF_8)), Map.of());
        } catch (IOException exception) {
            throw new AssertionError("Unexpected exception while parsing " + name, exception);
        }
        return resource;
    }

    private static String serialize(XtextResource resource) throws IOException {
        var output = new ByteArrayOutputStream();
        resource.save(output, Map.of());
        return output.toString(StandardCharsets.UTF_8);
    }
}
