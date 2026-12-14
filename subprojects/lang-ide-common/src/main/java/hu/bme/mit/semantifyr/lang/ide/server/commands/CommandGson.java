/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import hu.bme.mit.semantifyr.lang.ide.wire.DurationTypeAdapter;
import hu.bme.mit.semantifyr.lang.ide.wire.KotlinxTypeAdapter;
import hu.bme.mit.semantifyr.portfolios.PortfoliosResponse;
import hu.bme.mit.semantifyr.verifier.VerificationReport;
import java.time.Duration;

public final class CommandGson {

    public static final Gson INSTANCE = configure(new GsonBuilder()).create();

    public static GsonBuilder configure(GsonBuilder builder) {
        return builder.registerTypeAdapter(Duration.class, new DurationTypeAdapter())
                .registerTypeAdapter(
                        VerificationReport.class, new KotlinxTypeAdapter<>(VerificationReport.Companion.serializer()))
                .registerTypeAdapter(
                        PortfoliosResponse.class, new KotlinxTypeAdapter<>(PortfoliosResponse.Companion.serializer()));
    }

    private CommandGson() {}
}
