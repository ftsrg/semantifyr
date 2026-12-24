/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.wire;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import kotlin.Unit;
import kotlinx.serialization.KSerializer;
import kotlinx.serialization.json.Json;
import kotlinx.serialization.json.JsonKt;

public final class KotlinxTypeAdapter<T> extends TypeAdapter<T> {

    private static final Json JSON = JsonKt.Json(Json.Default, builder -> {
        builder.setEncodeDefaults(true);
        return Unit.INSTANCE;
    });

    private static final TypeAdapter<JsonElement> ELEMENT = new Gson().getAdapter(JsonElement.class);

    private final KSerializer<T> serializer;

    public KotlinxTypeAdapter(KSerializer<T> serializer) {
        this.serializer = serializer;
    }

    @Override
    public void write(JsonWriter out, T value) throws IOException {
        if (value == null) {
            out.nullValue();
            return;
        }
        out.jsonValue(JSON.encodeToString(serializer, value));
    }

    @Override
    public T read(JsonReader in) throws IOException {
        var element = ELEMENT.read(in);
        if (element.isJsonNull()) {
            return null;
        }
        return JSON.decodeFromString(serializer, element.toString());
    }
}
