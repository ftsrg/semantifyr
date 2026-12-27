/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

@file:Suppress("unused")

package hu.bme.mit.semantifyr.oxsts.model.metamodel

import hu.bme.mit.semantifyr.metamodel.AbstractMetaClass
import hu.bme.mit.semantifyr.metamodel.Bounds.MANY
import hu.bme.mit.semantifyr.metamodel.Bounds.ONE
import hu.bme.mit.semantifyr.metamodel.Bounds.ONE_OR_MORE
import hu.bme.mit.semantifyr.metamodel.EBoolean
import hu.bme.mit.semantifyr.metamodel.EDouble
import hu.bme.mit.semantifyr.metamodel.EInt
import hu.bme.mit.semantifyr.metamodel.EString
import hu.bme.mit.semantifyr.metamodel.MetaClass
import hu.bme.mit.semantifyr.metamodel.MetaEnum
import hu.bme.mit.semantifyr.metamodel.MetaPackage

object Oxsts : MetaPackage(
    name = "oxsts",
    nsUri = "http://www.bme.hu/mit/2023/oxsts",
    basePackage = "hu.bme.mit.semantifyr.oxsts.model",
    complianceLevel = "17.0",
) {
    object Element : AbstractMetaClass()

    object OxstsModelPackage : MetaClass(Namespace) {
        val imports by contains(MANY) { ImportStatement }
        val declarations by contains(MANY) { Declaration }
    }

    object TransitionDeclaration : MetaClass(ParametricDeclaration, RedefinableDeclaration) {
        val branches by contains(MANY) { SequenceOperation }
        val kind by attribute(TransitionKind, ONE)
        val abstract by attribute(EBoolean, ONE, default = false)
    }

    object SequenceOperation : MetaClass(Namespace, Operation) {
        val steps by contains(MANY) { Operation }
    }

    object Operation : AbstractMetaClass(Element)

    object HavocOperation : MetaClass(Operation) {
        val reference by contains(ONE) { Expression }
    }

    object AssignmentOperation : MetaClass(Operation) {
        val reference by contains(ONE) { Expression }
        val expression by contains(ONE) { Expression }
    }

    object ChoiceOperation : MetaClass(Operation) {
        val branches by contains(ONE_OR_MORE) { SequenceOperation }
    }

    object FeatureDeclaration : MetaClass(DomainDeclaration, Namespace, RedefinableDeclaration, PatternDefinition) {
        val superset by refers { FeatureDeclaration }
        val opposite by refers { FeatureDeclaration }
        val expression by contains { Expression }
        val kind by attribute(FeatureKind, ONE, default = FeatureKind.REFERENCE)
        val innerFeatures by contains(MANY) { FeatureDeclaration }
        val typeSpecification by contains { TypeSpecification }
    }

    object ClassDeclaration : MetaClass(TopLevelDeclaration, Namespace, TypeDeclaration) {
        val superTypes by refers(MANY) { ClassDeclaration }
        val abstract by attribute(EBoolean, ONE, default = false)
        val members by contains(MANY) { Declaration }
    }

    object InlineCall : MetaClass(InlineOperation) {
        val callExpression by contains { Expression }
    }

    object Expression : AbstractMetaClass(Element)

    object LiteralExpression : AbstractMetaClass(Expression)

    object LiteralInteger : MetaClass(LiteralExpression) {
        val value by attribute(EInt, ONE)
    }

    object LiteralBoolean : MetaClass(LiteralExpression) {
        val value by attribute(EBoolean, ONE)
    }

    object LiteralNothing : MetaClass(LiteralExpression)

    object ReferenceExpression : AbstractMetaClass(Expression)

    object OperatorExpression : AbstractMetaClass(Expression)

    object AssumptionOperation : MetaClass(Operation) {
        val expression by contains(ONE) { Expression }
    }

    object Multiplicity : AbstractMetaClass(Element)

    object SelfReference : MetaClass(DirectReferenceExpression) {
        val `class` by refers { ClassDeclaration }
    }

    object ElementReference : MetaClass(DirectReferenceExpression) {
        val element by refers(ONE) { NamedElement }
    }

    object InlineOperation : AbstractMetaClass(Operation)

    object Namespace : AbstractMetaClass(NamedElement)

    object IfOperation : MetaClass(Operation) {
        val guard by contains(ONE) { Expression }
        val body by contains(ONE) { SequenceOperation }
        val `else` by contains { SequenceOperation }
    }

    object InlineIfOperation : MetaClass(InlineOperation) {
        val guard by contains { Expression }
        val body by contains(ONE) { SequenceOperation }
        val `else` by contains { SequenceOperation }
    }

    object EnumLiteral : MetaClass(NamedElement)

    object EnumDeclaration : MetaClass(Namespace, TopLevelDeclaration, TypeDeclaration) {
        val literals by contains(ONE_OR_MORE) { EnumLiteral }
    }

    object PropertyDeclaration : MetaClass(ParametricDeclaration, RedefinableDeclaration) {
        val expression by contains { Expression }
        val abstract by attribute(EBoolean, ONE, default = false)
        val returnType by contains { TypeSpecification }
    }

    object VariableDeclaration : MetaClass(Declaration) {
        val expression by contains { Expression }
        val typeSpecification by contains { TypeSpecification }
    }

    object RecordDeclaration : MetaClass(Namespace, TopLevelDeclaration, TypeDeclaration) {
        val members by contains(MANY) { Declaration }
    }

    object ImportStatement : MetaClass(Element) {
        val importedPackage by refers(ONE) { OxstsModelPackage }
    }

    object PatternDeclaration : MetaClass(TopLevelDeclaration, ParametricDeclaration, PatternDefinition) {
        val error by attribute(EBoolean, ONE, default = false)
        val warning by attribute(EBoolean, ONE, default = false)
        val message by attribute(EString)
    }

    object PatternDefinition : AbstractMetaClass(NamedElement) {
        val bodies by contains(MANY) { Conjunction }
        val selfVariable by contains(transient = true) { PatternVariable }
    }

    object PatternQuantifier : AbstractMetaClass(Element) {
        val implicitVariables by contains(MANY, transient = true) { PatternVariable }
    }

    object Conjunction : MetaClass(PatternQuantifier) {
        val literals by contains(MANY) { PatternExpression }
    }

    object PatternExpression : AbstractMetaClass(Element)

    object PatternAtom : MetaClass(PatternExpression, PatternQuantifier) {
        val negated by attribute(EBoolean, ONE, default = false)
        val transitiveClosure by attribute(EBoolean, ONE, default = false)
        val symbol by refers(ONE) { NamedElement }
        val arguments by contains(MANY) { PatternVariableReference }
    }

    object PatternComparison : MetaClass(PatternExpression, PatternQuantifier) {
        val left by contains(ONE) { PatternExpression }
        val op by attribute(ComparisonOp, ONE)
        val right by contains(ONE) { PatternExpression }
    }

    object PatternArithmetic : MetaClass(PatternExpression) {
        val left by contains(ONE) { PatternExpression }
        val op by attribute(ArithmeticOp, ONE)
        val right by contains(ONE) { PatternExpression }
    }

    object PatternUnary : MetaClass(PatternExpression) {
        val op by attribute(UnaryOp, ONE)
        val body by contains(ONE) { PatternExpression }
    }

    object PatternAggregation : MetaClass(PatternExpression, PatternQuantifier) {
        val op by attribute(AggregationOp, ONE)
        val atom by contains(ONE) { PatternAtom }
        val value by contains { PatternExpression }
    }

    enum class AggregationOp {
        COUNT,
        SUM,
        MIN,
        MAX,
        ;

        companion object : MetaEnum<AggregationOp>(entries)
    }

    object PatternConstant : MetaClass(PatternExpression) {
        val value by contains(ONE) { Expression }
    }

    object PatternVariable : MetaClass(NamedElement)

    object PatternVariableReference : MetaClass(PatternExpression) {
        val variable by refers(ONE) { NamedElement }
        val singletonVariable by contains(transient = true) { PatternVariable }
    }

    object ParameterDeclaration : MetaClass(NamedElement) {
        val static by attribute(EBoolean, ONE, default = false)
        val typeSpecification by contains { TypeSpecification }
    }

    object BinaryOperator : AbstractMetaClass(OperatorExpression) {
        val left by contains(ONE) { Expression }
        val right by contains(ONE) { Expression }
    }

    object UnaryOperator : AbstractMetaClass(OperatorExpression) {
        val body by contains(ONE) { Expression }
    }

    enum class UnaryOp {
        PLUS,
        MINUS,
        ;

        companion object : MetaEnum<UnaryOp>(entries)
    }

    enum class ArithmeticOp {
        ADD,
        SUB,
        MUL,
        DIV,
        ;

        companion object : MetaEnum<ArithmeticOp>(entries)
    }

    object ComparisonOperator : MetaClass(BinaryOperator) {
        val op by attribute(ComparisonOp, ONE)
    }

    object ArithmeticBinaryOperator : MetaClass(BinaryOperator) {
        val op by attribute(ArithmeticOp, ONE)
    }

    object ArithmeticUnaryOperator : MetaClass(UnaryOperator) {
        val op by attribute(UnaryOp, ONE)
    }

    object NegationOperator : MetaClass(UnaryOperator)

    enum class ComparisonOp {
        LESS,
        LESS_EQ,
        GREATER,
        GREATER_EQ,
        EQ,
        NOT_EQ,
        ;

        companion object : MetaEnum<ComparisonOp>(entries)
    }

    object UnboundedMultiplicity : MetaClass(Multiplicity)

    object DefiniteMultiplicity : MetaClass(Multiplicity) {
        val expression by contains { Expression }
    }

    object NamedElement : AbstractMetaClass(Element) {
        val name by attribute(EString)
    }

    object BooleanOperator : MetaClass(BinaryOperator) {
        val op by attribute(BooleanOp, ONE)
    }

    enum class BooleanOp(val value: Int) {
        AND(4),
        OR(5),
        XOR(6),
        ;

        companion object : MetaEnum<BooleanOp>(entries, BooleanOp::value)
    }

    object NavigationSuffixExpression : MetaClass(PostfixUnaryExpression) {
        val member by refers(ONE) { NamedElement }
        val optional by attribute(EBoolean, ONE, default = false)
    }

    object IndexingSuffixExpression : MetaClass(PostfixUnaryExpression) {
        val index by contains(ONE) { Expression }
    }

    object CallSuffixExpression : MetaClass(PostfixUnaryExpression) {
        val arguments by contains(MANY) { Argument }
    }

    object ArrayLiteral : MetaClass(LiteralExpression) {
        val values by contains(MANY) { Expression }
        val repeatsLast by attribute(EBoolean, ONE, default = false)
    }

    object RecordLiteral : MetaClass(LiteralExpression) {
        val record by refers(ONE) { RecordDeclaration }
        val fields by contains(MANY) { FieldAssignment }
    }

    object FieldAssignment : MetaClass(Element) {
        val field by refers(ONE) { VariableDeclaration }
        val expression by contains(ONE) { Expression }
    }

    object Argument : MetaClass() {
        val parameter by refers { ParameterDeclaration }
        val expression by contains(ONE) { Expression }
    }

    object LiteralReal : MetaClass(LiteralExpression) {
        val value by attribute(EDouble, ONE)
    }

    object ParametricDeclaration : AbstractMetaClass(Declaration, Namespace) {
        val parameters by contains(MANY) { ParameterDeclaration }
    }

    object TopLevelDeclaration : AbstractMetaClass(Declaration)

    object Declaration : AbstractMetaClass(NamedElement, AnnotatedElement)

    object AnnotationDeclaration : MetaClass(TopLevelDeclaration, ParametricDeclaration)

    object Annotation : MetaClass() {
        val declaration by refers(ONE) { AnnotationDeclaration }
        val arguments by contains(MANY) { Argument }
    }

    enum class TransitionKind(val value: Int) {
        TRAN(0),
        INIT(2),
        ;

        companion object : MetaEnum<TransitionKind>(entries, TransitionKind::value)
    }

    object AnnotationContainer : MetaClass(Declaration) {
        val annotations by contains(MANY) { Annotation }
    }

    object AnnotatedElement : AbstractMetaClass(NamedElement) {
        val annotation by contains { AnnotationContainer }
    }

    enum class FeatureKind {
        REFERENCE,
        CONTAINMENT,
        CONTAINER,
        DERIVED,
        FEATURE,
        ;

        companion object : MetaEnum<FeatureKind>(entries)
    }

    object LiteralString : MetaClass(LiteralExpression) {
        val value by attribute(EString, ONE)
    }

    object DataTypeDeclaration : MetaClass(TopLevelDeclaration, TypeDeclaration)

    object TypeDeclaration : AbstractMetaClass(Declaration, DomainDeclaration)

    object DomainDeclaration : AbstractMetaClass(Declaration)

    object DirectReferenceExpression : AbstractMetaClass(ReferenceExpression)

    object PostfixUnaryExpression : AbstractMetaClass(ReferenceExpression) {
        val primary by contains(ONE) { Expression }
    }

    object InlineSeqFor : MetaClass(InlineForOperation)

    object InlineChoiceFor : MetaClass(InlineForOperation)

    object AbstractForOperation : AbstractMetaClass(Operation, Namespace) {
        val loopVariable by contains { VariableDeclaration }
        val rangeExpression by contains(ONE) { Expression }
        val body by contains(ONE) { SequenceOperation }
    }

    object LocalVarDeclarationOperation : MetaClass(VariableDeclaration, Operation)

    object ForOperation : MetaClass(AbstractForOperation)

    object InlineForOperation : AbstractMetaClass(AbstractForOperation, InlineOperation) {
        val `else` by contains { SequenceOperation }
    }

    object RangeExpression : MetaClass(BinaryOperator) {
        val exclusive by attribute(EBoolean, ONE, default = false)
    }

    object LiteralInfinity : MetaClass(LiteralExpression)

    object RedefinableDeclaration : MetaClass(Declaration) {
        val redefine by attribute(EBoolean, default = false)
        val redefined by refers { RedefinableDeclaration }
    }

    object InlinedOxsts : MetaClass(DomainDeclaration) {
        val initTransition by contains(ONE) { TransitionDeclaration }
        val mainTransition by contains(ONE) { TransitionDeclaration }
        val property by contains(ONE) { PropertyDeclaration }
        val variables by contains(MANY) { VariableDeclaration }
        val classDeclaration by refers(ONE) { ClassDeclaration }
        val rootFeature by contains { FeatureDeclaration }
        val witness by attribute(EBoolean, ONE, default = false)
        val timeScale by attribute(EInt, ONE, default = 1)
    }

    object TypeSpecification : MetaClass() {
        val multiplicity by contains { Multiplicity }
        val domain by refers { DomainDeclaration }
    }

    object TemporalOperator : AbstractMetaClass(OperatorExpression) {
        val body by contains(ONE) { Expression }
    }

    object AG : MetaClass(TemporalOperator)

    object EF : MetaClass(TemporalOperator)

    object CastExpression : MetaClass(UnaryOperator) {
        val typespecification by contains(ONE) { TypeSpecification }
    }

    object IfThenElse : MetaClass(OperatorExpression) {
        val guard by contains(ONE) { Expression }
        val then by contains(ONE) { Expression }
        val `else` by contains(ONE) { Expression }
    }
}
