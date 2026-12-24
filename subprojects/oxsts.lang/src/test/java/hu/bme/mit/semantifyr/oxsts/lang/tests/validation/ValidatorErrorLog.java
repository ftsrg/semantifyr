/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsValidator;
import java.util.List;
import java.util.function.Supplier;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

// A check that throws is logged by the validator, never reported, so the tests read the log.
final class ValidatorErrorLog {

    private ValidatorErrorLog() {}

    static <T> T recording(List<LogEvent> loggedErrors, Supplier<T> action) {
        var logger = (Logger) LogManager.getLogger(OxstsValidator.class);
        var appender = new AbstractAppender("validator-errors", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getLevel().isMoreSpecificThan(Level.ERROR)) {
                    loggedErrors.add(event.toImmutable());
                }
            }
        };
        appender.start();
        logger.addAppender(appender);
        try {
            return action.get();
        } finally {
            logger.removeAppender(appender);
            appender.stop();
        }
    }
}
