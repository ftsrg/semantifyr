/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.ExpressionModalityEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ImmutableTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.InvalidTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.NothingTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeCompatibility;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.resource.ILocationInFileProvider;
import org.eclipse.xtext.validation.AbstractDeclarativeValidator;
import org.eclipse.xtext.validation.EValidatorRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class ComposedOxstsValidator extends AbstractDeclarativeValidator {

    private static final Logger logger = LoggerFactory.getLogger(OxstsValidator.class);

    @Inject
    private ILocationInFileProvider locationInFileProvider;

    @Inject
    protected ExpressionTypeEvaluatorProvider typeEvaluatorProvider;

    @Inject
    protected ExpressionModalityEvaluatorProvider modalityEvaluatorProvider;

    @Inject
    protected TypeCompatibility typeCompatibility;

    // OxstsValidator registers the composed checks; a composed validator registering itself would run them twice
    @Override
    public void register(EValidatorRegistrar registrar) {}

    @Override
    protected List<EPackage> getEPackages() {
        return List.of();
    }

    @Override
    protected void handleExceptionDuringValidation(Throwable targetException) throws RuntimeException {
        logger.error("Exception during validation", targetException);
    }

    protected void acceptError(String message, EObject object, String code, String... issueData) {
        var region = locationInFileProvider.getFullTextRegion(object);
        acceptError(message, object, region.getOffset(), region.getLength(), code, issueData);
    }

    protected TypeEvaluation evaluateTypeSafely(Expression expression) {
        try {
            return typeEvaluatorProvider.evaluate(expression);
        } catch (EvaluationFailureException e) {
            return null;
        }
    }

    protected TypeEvaluation declaredType(EObject context, TypeSpecification typeSpecification) {
        try {
            return typeEvaluatorProvider.getEvaluator(context).fromTypeSpecification(typeSpecification);
        } catch (EvaluationFailureException e) {
            return InvalidTypeEvaluation.Instance;
        }
    }

    protected Modality evaluateModalitySafely(Expression expression) {
        try {
            return modalityEvaluatorProvider.evaluate(expression);
        } catch (EvaluationFailureException e) {
            return null;
        }
    }

    protected static String formatType(TypeEvaluation type) {
        if (type == null) {
            return "<unknown>";
        }
        if (type instanceof NothingTypeEvaluation) {
            return "nothing";
        }
        var domain = type.getDomain();
        var name = domain != null ? domain.getName() : "<invalid>";
        return name != null ? name : "<anonymous>";
    }

    protected void requireBoolean(Expression expression, String messagePrefix) {
        if (expression == null) {
            return;
        }
        var type = evaluateTypeSafely(expression);
        if (type == null || typeCompatibility.isClock(type, expression)) {
            return;
        }
        if (!typeCompatibility.isBoolean(type, expression)) {
            acceptError(messagePrefix + " (got " + formatType(type) + ").", expression, OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    protected void requireNumeric(Expression expression, String messagePrefix) {
        if (expression == null) {
            return;
        }
        var type = evaluateTypeSafely(expression);
        if (type == null || typeCompatibility.isClock(type, expression)) {
            return;
        }
        if (!typeCompatibility.isNumeric(type, expression)) {
            acceptError(messagePrefix + " (got " + formatType(type) + ").", expression, OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    // the quick fix inserts the cast to a class that both fits the value and the expected type
    protected String[] narrowingCastData(TypeEvaluation expected, TypeEvaluation actual, EObject context) {
        if (!(actual instanceof ImmutableTypeEvaluation)
                || !(typeCompatibility.unwrappedDomain(expected) instanceof ClassDeclaration castClass)) {
            return new String[0];
        }
        var castType = new ImmutableTypeEvaluation(castClass);
        if (!typeCompatibility.isAssignable(actual, castType, context)
                || !typeCompatibility.isAssignable(expected, castType, context)) {
            return new String[0];
        }
        return new String[] {castClass.getName(), EcoreUtil.getURI(castClass).toString()};
    }
}
