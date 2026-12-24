/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import org.eclipse.xtext.validation.ComposedChecks;

@ComposedChecks(
        validators = {
            InheritanceValidator.class,
            NameValidator.class,
            FeatureValidator.class,
            VariableValidator.class,
            ArrayValidator.class,
            RecordValidator.class,
            ClockValidator.class,
            CallValidator.class,
            AnnotationValidator.class,
            WriteValidator.class,
            TypeValidator.class,
            ModalityValidator.class,
            ExpressionValidator.class,
            PatternValidator.class,
        })
public class OxstsValidator extends AbstractOxstsValidator {}
