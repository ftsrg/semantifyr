/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang.ide.server.commands;

import com.google.inject.Inject;
import com.google.inject.Injector;
import hu.bme.mit.semantifyr.frontends.gamma.GammaFrontend;
import hu.bme.mit.semantifyr.lang.ide.server.OxstsInjector;
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup;

public class GammaFrontendFactory {

    @Inject
    protected Injector gammaInjector;

    @Inject
    protected OxstsInjector oxstsInjector;

    public GammaFrontend create(VerificationSetup.Ready setup) {
        return new GammaFrontend.Builder()
                .gammaInjector(gammaInjector)
                .oxstsInjector(oxstsInjector.get())
                .portfolio(setup.portfolio())
                .environment(setup.environment())
                .timeout(setup.timeout())
                .artifacts(setup.artifacts())
                .outputDirectory(setup.outputDirectory())
                .optimization(setup.optimization())
                .build();
    }
}
