/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

public class UnknownPortfolioException extends RuntimeException {

    private final String portfolioId;

    public UnknownPortfolioException(String portfolioId) {
        super("Unknown portfolio '" + portfolioId + "'");
        this.portfolioId = portfolioId;
    }

    public String getPortfolioId() {
        return portfolioId;
    }
}
