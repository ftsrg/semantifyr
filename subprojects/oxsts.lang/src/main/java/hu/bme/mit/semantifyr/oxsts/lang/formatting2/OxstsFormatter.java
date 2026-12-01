/*
 * SPDX-FileCopyrightText: 2023-2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.formatting2;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.*;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.formatting2.AbstractJavaFormatter;
import org.eclipse.xtext.formatting2.IFormattableDocument;
import org.eclipse.xtext.formatting2.IHiddenRegionFormatter;
import org.eclipse.xtext.formatting2.IHiddenRegionFormatting;
import org.eclipse.xtext.formatting2.ITextReplacer;
import org.eclipse.xtext.formatting2.regionaccess.IHiddenRegion;
import org.eclipse.xtext.formatting2.regionaccess.ISemanticRegion;
import org.eclipse.xtext.formatting2.regionaccess.ITextReplacement;

@SuppressWarnings("UnstableApiUsage")
public class OxstsFormatter extends AbstractJavaFormatter {

    @Override
    public ITextReplacer createHiddenRegionReplacer(IHiddenRegion region, IHiddenRegionFormatting formatting) {
        return new BlockEndHiddenRegionReplacer(region, formatting);
    }

    // The change serializer drops edits that start before its inserted text, so kept whitespace is extended.
    @Override
    protected List<ITextReplacement> postProcess(IFormattableDocument document, List<ITextReplacement> replacements) {
        var result = new ArrayList<ITextReplacement>();
        for (var replacement : super.postProcess(document, replacements)) {
            var text = replacement.getText();
            var replacementText = replacement.getReplacementText();
            if (!text.isEmpty()
                    && replacementText.length() > text.length()
                    && replacementText.startsWith(text)
                    && replacementText.isBlank()) {
                result.add(getTextRegionAccess()
                        .getRewriter()
                        .createReplacement(replacement.getEndOffset(), 0, replacementText.substring(text.length())));
            } else {
                result.add(replacement);
            }
        }
        return result;
    }

    @Override
    public void format(Object object, IFormattableDocument document) {
        // a parenthesized pattern term owns its parentheses, a call its argument list
        if (object instanceof PatternExpression expression && !(object instanceof PatternAtom)) {
            regionFor(expression).keywords("(").forEach(open -> {
                document.append(open, this::noSpace);
            });
            regionFor(expression).keywords(")").forEach(close -> {
                document.prepend(close, this::noSpace);
            });
        }
        if (object instanceof Expression expression) {
            regionFor(expression).keywords("(").forEach(open -> {
                document.append(open, this::noSpace);
            });
            regionFor(expression).keywords(")").forEach(close -> {
                document.prepend(close, this::noSpace);
            });
        }
        super.format(object, document);
    }

    protected void formatDeclaration(EObject declaration, IFormattableDocument document) {
        formatDeclarationStart(declaration, document);
        formatSemicolonedLine(declaration, document);
        formatCurlyBrackets(declaration, document);
        document.prepend(regionFor(declaration).keyword("("), this::noSpace);
        formatCallBrackets(declaration, document);
    }

    protected void formatDeclarationStart(EObject declaration, IFormattableDocument document) {
        if (startsFile(previousHiddenRegion(declaration))) {
            document.set(previousHiddenRegion(declaration), this::noSpace);
        } else if (startsPackageSection(declaration)) {
            document.set(previousHiddenRegion(declaration), this::blankLine);
        } else if (startsBlock(declaration)) {
            document.set(previousHiddenRegion(declaration), this::newLine);
        } else {
            document.set(previousHiddenRegion(declaration), this::twoLines);
        }
    }

    protected boolean startsFile(IHiddenRegion hiddenRegion) {
        return hiddenRegion != null
                && hiddenRegion.getPreviousSemanticRegion() == null
                && !hiddenRegion.containsComment();
    }

    protected boolean startsPackageSection(EObject declaration) {
        if (declaration.eContainer() instanceof OxstsModelPackage _package) {
            var siblings = declaration instanceof ImportStatement ? _package.getImports() : _package.getDeclarations();
            return siblings.indexOf(declaration) == 0;
        }
        return false;
    }

    protected boolean startsBlock(EObject declaration) {
        var hiddenRegion = previousHiddenRegion(declaration);
        if (hiddenRegion == null || hiddenRegion.getPreviousSemanticRegion() == null) {
            return false;
        }
        return hiddenRegion.getPreviousSemanticRegion().getText().equals("{");
    }

    protected void formatOperation(Operation operation, IFormattableDocument document) {
        document.set(previousHiddenRegion(operation), this::newLines);
        formatSemicolonedLine(operation, document);
        formatCurlyBrackets(operation, document);
        formatCallBrackets(operation, document);
    }

    protected void formatSemicolonedLine(EObject declaration, IFormattableDocument document) {
        document.prepend(regionFor(declaration).keyword(";"), this::noSpace);
    }

    protected void formatCurlyBrackets(EObject eObject, IFormattableDocument document) {
        document.prepend(regionFor(eObject).keyword("{"), this::oneSpace);
        document.prepend(regionFor(eObject).keyword("{"), this::noNewLine);
        document.prepend(regionFor(eObject).keyword("}"), this::newLine);
        document.interior(regionFor(eObject).keyword("{"), regionFor(eObject).keyword("}"), this::indent);
    }

    protected void formatTypeColon(EObject declaration, IFormattableDocument document) {
        document.prepend(regionFor(declaration).keyword(":"), this::noSpace);
        document.append(regionFor(declaration).keyword(":"), this::oneSpace);
    }

    protected void formatCallBrackets(EObject eObject, IFormattableDocument document) {
        document.append(regionFor(eObject).keyword("("), this::noSpace);
        document.prepend(regionFor(eObject).keyword(")"), this::noSpace);
    }

    protected void newLines(IHiddenRegionFormatter hrf) {
        hrf.setNewLines(1, 1, 2);
    }

    protected void noNewLine(IHiddenRegionFormatter hrf) {
        hrf.setNewLines(0);
    }

    protected void blankLine(IHiddenRegionFormatter hrf) {
        hrf.setNewLines(2);
    }

    protected void twoLines(IHiddenRegionFormatter hrf) {
        hrf.setNewLines(1, 2, 2);
    }

    protected void optionalNewLine(IHiddenRegionFormatter hrf) {
        hrf.setNewLines(0, 0, 1);
    }

    protected void format(OxstsModelPackage _package, IFormattableDocument document) {
        document.append(regionFor(_package).keyword("package"), this::oneSpace);

        _package.getImports().forEach(document::format);
        _package.getDeclarations().forEach(document::format);
    }

    protected void format(InlinedOxsts inlinedOxsts, IFormattableDocument document) {
        inlinedOxsts.getVariables().forEach(document::format);

        document.format(inlinedOxsts.getRootFeature());
        document.format(inlinedOxsts.getInitTransition());
        document.format(inlinedOxsts.getMainTransition());
        document.format(inlinedOxsts.getProperty());
    }

    protected void format(ImportStatement _import, IFormattableDocument document) {
        formatDeclaration(_import, document);

        document.append(regionFor(_import).keyword("import"), this::oneSpace);
    }

    protected void format(Annotation annotation, IFormattableDocument document) {
        document.prepend(regionFor(annotation).keyword("("), this::noSpace);
        formatCallBrackets(annotation, document);
        formatSemicolonedLine(annotation, document);

        document.append(regionFor(annotation).keyword("@"), this::noSpace);
        document.set(nextHiddenRegion(annotation), this::newLine);

        annotation.getArguments().forEach(document::format);
    }

    protected void format(AnnotationContainer annotationContainer, IFormattableDocument document) {
        annotationContainer.getAnnotations().forEach(document::format);
    }

    protected void format(DataTypeDeclaration dataTypeDeclaration, IFormattableDocument document) {
        formatDeclaration(dataTypeDeclaration, document);

        document.append(regionFor(dataTypeDeclaration).keyword("extern"), this::oneSpace);
        document.append(regionFor(dataTypeDeclaration).keyword("datatype"), this::oneSpace);

        document.format(dataTypeDeclaration.getAnnotation());
    }

    protected void format(EnumDeclaration enumDeclaration, IFormattableDocument document) {
        formatDeclaration(enumDeclaration, document);

        document.append(regionFor(enumDeclaration).keyword("enum"), this::oneSpace);

        document.format(enumDeclaration.getAnnotation());

        enumDeclaration.getLiterals().forEach(document::format);
    }

    protected void format(EnumLiteral literal, IFormattableDocument document) {
        document.prepend(regionFor(literal).feature(OxstsPackage.Literals.NAMED_ELEMENT__NAME), this::newLine);
        document.append(regionFor(literal).feature(OxstsPackage.Literals.NAMED_ELEMENT__NAME), this::noSpace);
    }

    protected void format(RecordDeclaration recordDeclaration, IFormattableDocument document) {
        formatDeclaration(recordDeclaration, document);

        document.append(regionFor(recordDeclaration).keyword("record"), this::oneSpace);

        document.format(recordDeclaration.getAnnotation());

        recordDeclaration.getMembers().forEach(document::format);
    }

    protected void format(ClassDeclaration classDeclaration, IFormattableDocument document) {
        formatDeclaration(classDeclaration, document);

        document.append(regionFor(classDeclaration).keyword("abstract"), this::oneSpace);
        document.append(regionFor(classDeclaration).keyword("class"), this::oneSpace);
        document.surround(regionFor(classDeclaration).keyword(":"), this::oneSpace);

        regionFor(classDeclaration).keywords(",").forEach(comma -> {
            document.prepend(comma, this::noSpace);
            document.append(comma, this::oneSpace);
        });

        document.format(classDeclaration.getAnnotation());

        classDeclaration.getMembers().forEach(document::format);
    }

    protected void format(AnnotationDeclaration annotationDeclaration, IFormattableDocument document) {
        formatDeclaration(annotationDeclaration, document);

        document.append(regionFor(annotationDeclaration).keyword("annotation"), this::oneSpace);

        annotationDeclaration.getParameters().forEach(document::format);
    }

    protected void format(PatternDeclaration patternDeclaration, IFormattableDocument document) {
        formatPatternHeader(patternDeclaration, document);

        document.append(regionFor(patternDeclaration).keyword("error"), this::oneSpace);
        document.append(regionFor(patternDeclaration).keyword("pred"), this::oneSpace);
        document.prepend(regionFor(patternDeclaration).keyword("<->"), this::oneSpace);

        for (var clause : patternDeclaration.getBodies()) {
            formatPatternCase(clause, document);
            document.format(clause);
        }
    }

    protected void format(PatternFunctionDeclaration functionDeclaration, IFormattableDocument document) {
        formatPatternHeader(functionDeclaration, document);

        document.append(
                regionFor(functionDeclaration).feature(OxstsPackage.Literals.PATTERN_FUNCTION_DECLARATION__RETURN_TYPE),
                this::oneSpace);
        document.prepend(regionFor(functionDeclaration).keyword("="), this::oneSpace);

        for (var patternCase : functionDeclaration.getCases()) {
            formatPatternCase(patternCase, document);
            document.format(patternCase);
        }
    }

    protected void format(PatternCase patternCase, IFormattableDocument document) {
        document.surround(regionFor(patternCase).keyword("->"), this::oneSpace);

        document.format(patternCase.getCondition());
        document.format(patternCase.getValue());
    }

    // the parameter list, and the semicolons between cases on lines of their own, as Refinery writes them
    protected void formatPatternHeader(ParametricDeclaration declaration, IFormattableDocument document) {
        formatDeclarationStart(declaration, document);

        document.prepend(regionFor(declaration).keyword("("), this::noSpace);
        formatCallBrackets(declaration, document);
        formatCommas(regionFor(declaration).keywords(","), document);
        for (var parameter : declaration.getParameters()) {
            if (parameter.getTypeSpecification() != null) {
                document.set(nextHiddenRegion(parameter.getTypeSpecification()), this::oneSpace);
            }
        }
        regionFor(declaration).keywords(";").forEach(semicolon -> {
            document.prepend(semicolon, this::newLine);
        });
        document.prepend(regionFor(declaration).keyword("."), this::noSpace);

        document.format(declaration.getAnnotation());
    }

    // a case is indented under the header
    protected void formatPatternCase(EObject patternCase, IFormattableDocument document) {
        document.set(previousHiddenRegion(patternCase), this::newLine);
        document.set(previousHiddenRegion(patternCase), nextHiddenRegion(patternCase), this::indent);
    }

    protected void format(Conjunction conjunction, IFormattableDocument document) {
        regionFor(conjunction).keywords(",").forEach(comma -> {
            document.prepend(comma, this::noSpace);
            document.append(comma, this::newLine);
        });

        conjunction.getLiterals().forEach(document::format);
    }

    protected void format(PatternAtom patternAtom, IFormattableDocument document) {
        document.append(regionFor(patternAtom).keyword("!"), this::noSpace);
        document.prepend(regionFor(patternAtom).keyword("+"), this::noSpace);
        document.prepend(regionFor(patternAtom).keyword("("), this::noSpace);
        formatCallBrackets(patternAtom, document);
        formatCommas(regionFor(patternAtom).keywords(","), document);
    }

    protected void format(PatternComparison patternComparison, IFormattableDocument document) {
        document.surround(
                regionFor(patternComparison).feature(OxstsPackage.Literals.PATTERN_COMPARISON__OP), this::oneSpace);

        document.format(patternComparison.getLeft());
        document.format(patternComparison.getRight());
    }

    protected void format(PatternArithmetic patternArithmetic, IFormattableDocument document) {
        document.surround(
                regionFor(patternArithmetic).feature(OxstsPackage.Literals.PATTERN_ARITHMETIC__OP), this::oneSpace);

        document.format(patternArithmetic.getLeft());
        document.format(patternArithmetic.getRight());
    }

    protected void format(PatternAggregation patternAggregation, IFormattableDocument document) {
        document.append(
                regionFor(patternAggregation).feature(OxstsPackage.Literals.PATTERN_AGGREGATION__AGGREGATOR),
                this::oneSpace);
        document.append(regionFor(patternAggregation).keyword("{"), this::oneSpace);
        document.prepend(regionFor(patternAggregation).keyword("}"), this::oneSpace);
        document.surround(regionFor(patternAggregation).keyword("->"), this::oneSpace);

        document.format(patternAggregation.getAtom());
        document.format(patternAggregation.getValue());
    }

    protected void formatCommas(List<ISemanticRegion> commas, IFormattableDocument document) {
        commas.forEach(comma -> {
            document.prepend(comma, this::noSpace);
            document.append(comma, this::oneSpace);
        });
    }

    protected void format(TypeSpecification typeSpecification, IFormattableDocument document) {
        if (typeSpecification.getMultiplicity() != null) {
            document.set(previousHiddenRegion(typeSpecification.getMultiplicity()), this::noSpace);
        }

        document.format(typeSpecification.getMultiplicity());
    }

    protected void format(VariableDeclaration variableDeclaration, IFormattableDocument document) {
        formatDeclaration(variableDeclaration, document);

        formatTypeColon(variableDeclaration, document);

        document.append(regionFor(variableDeclaration).keyword("var"), this::oneSpace);
        document.surround(regionFor(variableDeclaration).keyword(":="), this::oneSpace);

        document.format(variableDeclaration.getTypeSpecification());
        document.format(variableDeclaration.getExpression());
        document.format(variableDeclaration.getAnnotation());
    }

    protected void format(PropertyDeclaration propertyDeclaration, IFormattableDocument document) {
        formatDeclaration(propertyDeclaration, document);

        document.append(regionFor(propertyDeclaration).keyword("redefine"), this::oneSpace);
        document.append(regionFor(propertyDeclaration).keyword("abstract"), this::oneSpace);
        document.append(regionFor(propertyDeclaration).keyword("prop"), this::oneSpace);
        document.append(regionFor(propertyDeclaration).keyword("return"), this::oneSpace);
        document.prepend(regionFor(propertyDeclaration).keyword(":"), this::noSpace);
        document.append(regionFor(propertyDeclaration).keyword(":"), this::oneSpace);
        document.append(regionFor(propertyDeclaration).keyword("{"), this::newLine);

        document.format(propertyDeclaration.getReturnType());
        document.format(propertyDeclaration.getExpression());
        document.format(propertyDeclaration.getAnnotation());

        propertyDeclaration.getParameters().forEach(document::format);
    }

    protected void format(TransitionDeclaration transitionDeclaration, IFormattableDocument document) {
        formatDeclaration(transitionDeclaration, document);

        document.append(regionFor(transitionDeclaration).keyword("redefine"), this::oneSpace);
        document.append(regionFor(transitionDeclaration).keyword("abstract"), this::oneSpace);
        document.append(
                regionFor(transitionDeclaration).feature(OxstsPackage.Literals.TRANSITION_DECLARATION__KIND),
                this::oneSpace);
        document.surround(regionFor(transitionDeclaration).keyword("or"), this::oneSpace);

        document.format(transitionDeclaration.getAnnotation());

        transitionDeclaration.getParameters().forEach(document::format);
        transitionDeclaration.getBranches().forEach(document::format);
    }

    protected void format(FeatureDeclaration featureDeclaration, IFormattableDocument document) {
        formatDeclaration(featureDeclaration, document);

        formatTypeColon(featureDeclaration, document);

        document.append(regionFor(featureDeclaration).keyword("redefine"), this::oneSpace);
        document.append(regionFor(featureDeclaration).keyword("global"), this::oneSpace);
        document.append(regionFor(featureDeclaration).keyword("derived"), this::oneSpace);
        document.append(
                regionFor(featureDeclaration).feature(OxstsPackage.Literals.FEATURE_DECLARATION__KIND), this::oneSpace);
        document.surround(regionFor(featureDeclaration).keyword("subsets"), this::oneSpace);
        document.surround(regionFor(featureDeclaration).keyword("opposite"), this::oneSpace);
        document.surround(regionFor(featureDeclaration).keyword("redefines"), this::oneSpace);

        document.surround(regionFor(featureDeclaration).keyword("="), this::oneSpace);

        document.prepend(allRegionsFor(featureDeclaration).keyword(","), this::noSpace);
        document.append(allRegionsFor(featureDeclaration).keyword(","), this::oneSpace);

        document.format(featureDeclaration.getTypeSpecification());
        document.format(featureDeclaration.getExpression());
        document.format(featureDeclaration.getAnnotation());

        featureDeclaration.getInnerFeatures().forEach(document::format);
    }

    protected void format(HavocOperation havocOperation, IFormattableDocument document) {
        formatOperation(havocOperation, document);

        document.append(regionFor(havocOperation).keyword("havoc"), this::noSpace);

        document.format(havocOperation.getReference());
    }

    protected void format(AssumptionOperation assumptionOperation, IFormattableDocument document) {
        formatOperation(assumptionOperation, document);

        document.append(regionFor(assumptionOperation).keyword("assume"), this::noSpace);

        document.format(assumptionOperation.getExpression());
    }

    protected void format(AssignmentOperation assignmentOperation, IFormattableDocument document) {
        formatOperation(assignmentOperation, document);

        document.surround(regionFor(assignmentOperation).keyword(":="), this::oneSpace);

        document.format(assignmentOperation.getReference());
        document.format(assignmentOperation.getExpression());
    }

    protected void format(SequenceOperation sequenceOperation, IFormattableDocument document) {
        // do not add new line before sequences
        formatSemicolonedLine(sequenceOperation, document);
        formatCurlyBrackets(sequenceOperation, document);

        sequenceOperation.getSteps().forEach(document::format);
    }

    protected void format(ChoiceOperation choiceOperation, IFormattableDocument document) {
        formatOperation(choiceOperation, document);

        document.append(regionFor(choiceOperation).keyword("choice"), this::oneSpace);
        document.surround(regionFor(choiceOperation).keyword("or"), this::oneSpace);

        choiceOperation.getBranches().forEach(document::format);
    }

    protected void format(IfOperation ifOperation, IFormattableDocument document) {
        formatOperation(ifOperation, document);

        document.append(regionFor(ifOperation).keyword("if"), this::oneSpace);
        document.surround(regionFor(ifOperation).keyword("else"), this::oneSpace);

        document.format(ifOperation.getGuard());
        document.format(ifOperation.getBody());
        document.format(ifOperation.getElse());
    }

    protected void format(ForOperation forOperation, IFormattableDocument document) {
        formatOperation(forOperation, document);

        document.set(previousHiddenRegion(forOperation.getLoopVariable()), this::noSpace);
        document.append(regionFor(forOperation).keyword("for"), this::oneSpace);
        document.surround(regionFor(forOperation).keyword("in"), this::oneSpace);

        document.format(forOperation.getRangeExpression());
        document.format(forOperation.getBody());
    }

    protected void format(LocalVarDeclarationOperation localVarDeclarationOperation, IFormattableDocument document) {
        formatOperation(localVarDeclarationOperation, document);

        formatTypeColon(localVarDeclarationOperation, document);

        document.append(regionFor(localVarDeclarationOperation).keyword("var"), this::oneSpace);
        document.surround(regionFor(localVarDeclarationOperation).keyword(":="), this::oneSpace);

        document.format(localVarDeclarationOperation.getTypeSpecification());
        document.format(localVarDeclarationOperation.getExpression());
        document.format(localVarDeclarationOperation.getAnnotation());
    }

    protected void format(InlineCall inlineCall, IFormattableDocument document) {
        formatOperation(inlineCall, document);

        document.append(regionFor(inlineCall).keyword("inline"), this::oneSpace);

        document.format(inlineCall.getCallExpression());
    }

    protected void format(InlineSeqFor inlineFor, IFormattableDocument document) {
        formatOperation(inlineFor, document);

        document.append(regionFor(inlineFor).keyword("inline"), this::oneSpace);
        document.surround(regionFor(inlineFor).keyword("for"), this::oneSpace);
        document.surround(regionFor(inlineFor).keyword("seq"), this::oneSpace);
        document.surround(regionFor(inlineFor).keyword("else"), this::oneSpace);

        document.surround(regionFor(inlineFor).keyword("in"), this::oneSpace);

        document.format(inlineFor.getRangeExpression());
        document.format(inlineFor.getBody());
        document.format(inlineFor.getElse());
    }

    protected void format(InlineChoiceFor inlineFor, IFormattableDocument document) {
        formatOperation(inlineFor, document);

        document.append(regionFor(inlineFor).keyword("inline"), this::oneSpace);
        document.surround(regionFor(inlineFor).keyword("for"), this::oneSpace);
        document.surround(regionFor(inlineFor).keyword("choice"), this::oneSpace);
        document.surround(regionFor(inlineFor).keyword("else"), this::oneSpace);

        document.surround(regionFor(inlineFor).keyword("in"), this::oneSpace);

        document.format(inlineFor.getRangeExpression());
        document.format(inlineFor.getBody());
        document.format(inlineFor.getElse());
    }

    protected void format(InlineIfOperation inlineIfOperation, IFormattableDocument document) {
        formatOperation(inlineIfOperation, document);

        document.append(regionFor(inlineIfOperation).keyword("inline"), this::oneSpace);
        document.surround(regionFor(inlineIfOperation).keyword("if"), this::oneSpace);
        document.surround(regionFor(inlineIfOperation).keyword("else"), this::oneSpace);

        document.format(inlineIfOperation.getGuard());
        document.format(inlineIfOperation.getBody());
        document.format(inlineIfOperation.getElse());
    }

    protected void format(Multiplicity multiplicity, IFormattableDocument document) {
        document.surround(regionFor(multiplicity).keyword("["), this::noSpace);
        document.prepend(regionFor(multiplicity).keyword("]"), this::noSpace);

        if (multiplicity instanceof DefiniteMultiplicity definiteMultiplicity) {
            document.format(definiteMultiplicity.getExpression());
        }
    }

    protected void format(ParameterDeclaration parameterDeclaration, IFormattableDocument document) {
        document.set(previousHiddenRegion(parameterDeclaration), this::optionalNewLine);
        document.set(nextHiddenRegion(parameterDeclaration), this::noSpace);
        formatTypeColon(parameterDeclaration, document);

        document.format(parameterDeclaration.getTypeSpecification());
    }

    protected void format(Argument argument, IFormattableDocument document) {
        document.set(previousHiddenRegion(argument), this::optionalNewLine);
        document.surround(regionFor(argument).keyword("="), this::oneSpace);
        document.set(nextHiddenRegion(argument), this::noSpace);

        document.format(argument.getExpression());
    }

    protected void format(RangeExpression rangeExpression, IFormattableDocument document) {
        document.surround(regionFor(rangeExpression).keyword(".."), this::noSpace);
        document.surround(regionFor(rangeExpression).keyword("..<"), this::noSpace);

        document.format(rangeExpression.getLeft());
        document.format(rangeExpression.getRight());
    }

    protected void format(ComparisonOperator comparisonOperator, IFormattableDocument document) {
        document.surround(
                regionFor(comparisonOperator).feature(OxstsPackage.Literals.COMPARISON_OPERATOR__OP), this::oneSpace);

        document.format(comparisonOperator.getLeft());
        document.format(comparisonOperator.getRight());
    }

    protected void format(ArithmeticBinaryOperator arithmeticBinaryOperator, IFormattableDocument document) {
        document.surround(
                regionFor(arithmeticBinaryOperator).feature(OxstsPackage.Literals.ARITHMETIC_BINARY_OPERATOR__OP),
                this::oneSpace);

        document.format(arithmeticBinaryOperator.getLeft());
        document.format(arithmeticBinaryOperator.getRight());
    }

    protected void format(BooleanOperator booleanOperator, IFormattableDocument document) {
        document.surround(
                regionFor(booleanOperator).feature(OxstsPackage.Literals.BOOLEAN_OPERATOR__OP), this::oneSpace);

        document.format(booleanOperator.getLeft());
        document.format(booleanOperator.getRight());
    }

    protected void format(TemporalOperator temporalOperator, IFormattableDocument document) {
        allRegionsFor(temporalOperator).keywords("EF", "AG").forEach(r -> document.append(r, this::oneSpace));

        document.format(temporalOperator.getBody());
    }

    protected void format(IfThenElse ifThenElse, IFormattableDocument document) {
        document.append(regionFor(ifThenElse).keyword("if"), this::oneSpace);
        document.surround(regionFor(ifThenElse).keyword("then"), this::oneSpace);
        document.surround(regionFor(ifThenElse).keyword("else"), this::oneSpace);

        document.format(ifThenElse.getGuard());
        document.format(ifThenElse.getThen());
        document.format(ifThenElse.getElse());
    }

    protected void format(CastExpression castExpression, IFormattableDocument document) {
        document.surround(regionFor(castExpression).keyword("as"), this::oneSpace);

        document.format(castExpression.getBody());
        document.format(castExpression.getTypespecification());
    }

    protected void format(ArithmeticUnaryOperator unaryOperator, IFormattableDocument document) {
        document.set(previousHiddenRegion(unaryOperator.getBody()), this::noSpace);

        document.format(unaryOperator.getBody());
    }

    protected void format(NegationOperator unaryOperator, IFormattableDocument document) {
        document.set(previousHiddenRegion(unaryOperator.getBody()), this::noSpace);

        document.format(unaryOperator.getBody());
    }

    protected void format(ArrayLiteral arrayLiteral, IFormattableDocument document) {
        document.append(regionFor(arrayLiteral).keyword("["), this::noSpace);
        document.prepend(regionFor(arrayLiteral).keyword("]"), this::noSpace);
        regionFor(arrayLiteral).keywords(",").forEach(comma -> {
            document.prepend(comma, this::noSpace);
            document.append(comma, this::oneSpace);
        });

        arrayLiteral.getValues().forEach(document::format);
    }

    protected void format(RecordLiteral recordLiteral, IFormattableDocument document) {
        var open = regionFor(recordLiteral).keyword("{");
        var close = regionFor(recordLiteral).keyword("}");
        document.prepend(open, this::oneSpace);
        document.prepend(allRegionsFor(recordLiteral).keyword(","), this::noSpace);
        if (spansLines(recordLiteral)) {
            document.prepend(close, this::newLine);
            document.interior(open, close, this::indent);
        } else {
            document.prepend(close, this::oneSpace);
        }

        recordLiteral.getFields().forEach(document::format);
    }

    // a literal written over several lines keeps one field per line and its closing brace on a line of its own
    protected boolean spansLines(RecordLiteral recordLiteral) {
        var region = getTextRegionAccess().regionForEObject(recordLiteral);
        return region != null && region.getText().contains("\n");
    }

    protected void format(FieldAssignment fieldAssignment, IFormattableDocument document) {
        if (fieldAssignment.eContainer() instanceof RecordLiteral recordLiteral && spansLines(recordLiteral)) {
            document.set(previousHiddenRegion(fieldAssignment), this::newLine);
        } else {
            document.set(previousHiddenRegion(fieldAssignment), this::oneSpace);
        }
        document.surround(regionFor(fieldAssignment).keyword("="), this::oneSpace);

        document.format(fieldAssignment.getExpression());
    }

    protected void format(SelfReference selfReference, IFormattableDocument document) {
        document.surround(regionFor(selfReference).keyword("@"), this::noSpace);
    }

    protected void format(NavigationSuffixExpression postfixUnaryExpression, IFormattableDocument document) {
        document.surround(regionFor(postfixUnaryExpression).keyword("."), this::noSpace);
        document.surround(regionFor(postfixUnaryExpression).keyword("?"), this::noSpace);

        document.format(postfixUnaryExpression.getPrimary());
    }

    protected void format(CallSuffixExpression postfixUnaryExpression, IFormattableDocument document) {
        document.prepend(regionFor(postfixUnaryExpression).keyword("("), this::noSpace);
        formatCallBrackets(postfixUnaryExpression, document);

        document.format(postfixUnaryExpression.getPrimary());

        postfixUnaryExpression.getArguments().forEach(document::format);
    }

    protected void format(IndexingSuffixExpression postfixUnaryExpression, IFormattableDocument document) {
        document.surround(regionFor(postfixUnaryExpression).keyword("["), this::noSpace);
        document.prepend(regionFor(postfixUnaryExpression).keyword("]"), this::noSpace);

        document.format(postfixUnaryExpression.getPrimary());
        document.format(postfixUnaryExpression.getIndex());
    }
}
