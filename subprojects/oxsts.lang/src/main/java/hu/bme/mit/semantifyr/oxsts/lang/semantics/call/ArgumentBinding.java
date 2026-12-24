/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.call;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import java.util.List;

public record ArgumentBinding(
        List<Argument> boundArguments,
        boolean excessArguments,
        Argument firstNamed,
        List<Argument> positionalAfterNamed,
        List<Argument> boundTwice,
        List<ParameterDeclaration> unboundRequired) {}
