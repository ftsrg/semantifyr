/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.expression.ExpressionEvaluationSerializer
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.caseClass
import hu.bme.mit.semantifyr.compiler.pipeline.utils.pathFromRoot
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.naming.QualifiedName
import java.math.BigInteger

class PatternViolationReporter @Inject constructor(
    private val expressionEvaluationSerializer: ExpressionEvaluationSerializer,
    private val oxstsQualifiedNameProvider: OxstsQualifiedNameProvider,
) {

    fun diagnosticsOf(
        instanceTree: InstanceTree,
        violations: List<PatternViolation>,
    ): List<LocatedPatternViolation> {
        val caseClass = instanceTree.caseClass
        val caseFile = EcoreUtil2.getContainerOfType(caseClass, OxstsModelPackage::class.java)
        val casePackageName = oxstsQualifiedNameProvider.getFullyQualifiedName(caseFile)
        return violations.map {
            val instance = when (it) {
                is PatternViolation.ErrorPredicate -> firstInstanceOrNull(it.match)
                is PatternViolation.WarningPredicate -> firstInstanceOrNull(it.match)
                is PatternViolation.Multiplicity -> it.holder
            }
            val location = instance?.let { located ->
                locationOrNull(located, caseFile, casePackageName)
            } ?: caseClass
            LocatedPatternViolation(it, location, descriptionOf(it))
        }
    }

    private fun firstInstanceOrNull(match: PatternMatch): Instance? {
        return match.arguments.firstNotNullOfOrNull {
            it as? Instance
        }
    }

    private fun locationOrNull(
        instance: Instance,
        caseFile: OxstsModelPackage,
        casePackageName: QualifiedName?,
    ): EObject? {
        return instance.pathFromRoot().asReversed().map {
            it.domain
        }.firstOrNull {
            it is FeatureDeclaration && isInCasePackage(it, caseFile, casePackageName)
        }
    }

    private fun isInCasePackage(
        element: EObject,
        caseFile: OxstsModelPackage,
        casePackageName: QualifiedName?,
    ): Boolean {
        val file = EcoreUtil2.getContainerOfType(element, OxstsModelPackage::class.java) ?: return false
        if (casePackageName == null) {
            return file == caseFile
        }
        return oxstsQualifiedNameProvider.getFullyQualifiedName(file) == casePackageName
    }

    private fun descriptionOf(violation: PatternViolation): String {
        return when (violation) {
            is PatternViolation.ErrorPredicate -> matchDescriptionOf("Error", violation.definition, violation.match)
            is PatternViolation.WarningPredicate -> matchDescriptionOf("Warning", violation.definition, violation.match)
            is PatternViolation.Multiplicity -> "Derived feature '${violation.definition.name}' of ${textOf(violation.holder)} holds ${violation.count} instance(s), outside its multiplicity [${expressionEvaluationSerializer.serialize(violation.range)}]"
        }
    }

    private fun matchDescriptionOf(
        kind: String,
        definition: PatternDeclaration,
        match: PatternMatch,
    ): String {
        val message = definition.message ?: "$kind predicate '${definition.name}' matches"
        val arguments = match.arguments.joinToString(", ", "(", ")") {
            textOf(it)
        }
        return "$message $arguments"
    }

    private fun textOf(value: Any): String {
        if (value is BigInteger) {
            return value.toString()
        }
        return expressionEvaluationSerializer.serialize(RefineryValueConverter.evaluationOf(value))
    }

}
