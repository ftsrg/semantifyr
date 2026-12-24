/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.wire;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class DurationTypeAdapterTest {

    private record Timed(Duration elapsed) {}

    private final Gson gson = new GsonBuilder()
            .registerTypeAdapter(Duration.class, new DurationTypeAdapter())
            .create();

    @Test
    void aDurationIsWrittenAsAnIsoString() {
        assertThat(gson.toJson(new Timed(Duration.ofMillis(90_500)))).isEqualTo("{\"elapsed\":\"PT1M30.5S\"}");
    }

    @Test
    void aDurationIsReadBackFromItsIsoString() {
        assertThat(gson.fromJson("{\"elapsed\":\"PT1M30.5S\"}", Timed.class))
                .isEqualTo(new Timed(Duration.ofMillis(90_500)));
    }

    @Test
    void anAbsentDurationStaysNullBothWays() {
        assertThat(gson.toJson(new Timed(null), Timed.class)).isEqualTo("{}");
        assertThat(gson.fromJson("{\"elapsed\":null}", Timed.class)).isEqualTo(new Timed(null));
    }
}
