/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.metamodel

import org.eclipse.emf.codegen.ecore.genmodel.GenModelPackage
import org.eclipse.emf.common.util.Diagnostic
import org.eclipse.emf.ecore.EClass
import org.eclipse.emf.ecore.EClassifier
import org.eclipse.emf.ecore.EDataType
import org.eclipse.emf.ecore.EEnum
import org.eclipse.emf.ecore.ENamedElement
import org.eclipse.emf.ecore.EPackage
import org.eclipse.emf.ecore.EStructuralFeature
import org.eclipse.emf.ecore.ETypedElement
import org.eclipse.emf.ecore.EcoreFactory
import org.eclipse.emf.ecore.EcorePackage
import org.eclipse.emf.ecore.util.Diagnostician
import org.eclipse.emf.ecore.util.EcoreUtil
import kotlin.enums.EnumEntries
import kotlin.reflect.KProperty

enum class Bounds(val lower: Int, val upper: Int) {
    OPTIONAL(0, 1),
    ONE(1, 1),
    MANY(0, ETypedElement.UNBOUNDED_MULTIPLICITY),
    ONE_OR_MORE(1, ETypedElement.UNBOUNDED_MULTIPLICITY),
}

private val factory = EcoreFactory.eINSTANCE

abstract class MetaPackage(
    private val name: String,
    private val nsUri: String,
    private val basePackage: String,
    private val complianceLevel: String,
) {
    fun toEPackage(): EPackage {
        val classifiers = javaClass.declaredClasses.sortedBy { it.simpleName }.map { nested ->
            val classifier = if (nested.isEnum) {
                nested.declaredFields.singleOrNull {
                    MetaEnum::class.java.isAssignableFrom(it.type)
                }?.get(null) as? MetaEnum<*>
            } else {
                nested.declaredFields.singleOrNull { it.name == "INSTANCE" }?.get(null) as? MetaClass
            }
            classifier ?: error("${nested.simpleName} in $name is neither a MetaClass object nor an enum with a MetaEnum companion")
        }
        val ePackage = factory.createEPackage()
        ePackage.name = name
        ePackage.nsURI = nsUri
        ePackage.nsPrefix = name
        EcoreUtil.setAnnotation(ePackage, GenModelPackage.eNS_URI, "basePackage", basePackage)
        EcoreUtil.setAnnotation(ePackage, GenModelPackage.eNS_URI, "complianceLevel", complianceLevel)
        val eClassifiers = classifiers.associateWith { it.create() }
        ePackage.eClassifiers += eClassifiers.values
        classifiers.filterIsInstance<MetaClass>().forEach {
            it.link(eClassifiers.getValue(it) as EClass) { classifier, owner ->
                eClassifiers[classifier] ?: error("$classifier in $owner is not nested in $name")
            }
        }
        val errors = Diagnostician.INSTANCE.validate(ePackage).children.filter { it.severity == Diagnostic.ERROR }
        check(errors.isEmpty()) {
            errors.joinToString("\n") {
                "${label(it.data.first())}: ${it.message}"
            }
        }
        return ePackage
    }

    private fun label(element: Any?): String {
        return when (element) {
            is EStructuralFeature -> "${element.eContainingClass.name}.${element.name}"
            is ENamedElement -> element.name
            else -> element.toString()
        }
    }
}

sealed class MetaClassifier {
    abstract fun create(): EClassifier
}

sealed interface MetaDataType<T>

abstract class EcoreDataType<T>(val eDataType: EDataType) : MetaDataType<T>

object EString : EcoreDataType<String>(EcorePackage.Literals.ESTRING)

object EInt : EcoreDataType<Int>(EcorePackage.Literals.EINT)

object EBoolean : EcoreDataType<Boolean>(EcorePackage.Literals.EBOOLEAN)

object EDouble : EcoreDataType<Double>(EcorePackage.Literals.EDOUBLE)

abstract class MetaEnum<E : Enum<E>>(
    private val entries: EnumEntries<E>,
    private val value: (E) -> Int = { it.ordinal },
) : MetaClassifier(),
    MetaDataType<E> {
    override fun create(): EEnum {
        val eEnum = factory.createEEnum()
        eEnum.name = toString()
        entries.forEach {
            val literal = factory.createEEnumLiteral()
            literal.name = it.name
            literal.value = value(it)
            eEnum.eLiterals += literal
        }
        return eEnum
    }

    override fun toString(): String {
        return entries.first().declaringJavaClass.simpleName
    }
}

abstract class MetaClass(private vararg val supertypes: MetaClass) : MetaClassifier() {
    private val features = mutableMapOf<String, MetaFeature>()

    protected fun contains(
        bounds: Bounds = Bounds.OPTIONAL,
        transient: Boolean = false,
        type: () -> MetaClass,
    ): MetaFeature {
        return MetaReference(bounds, containment = true, transient = transient, type = type)
    }

    protected fun refers(bounds: Bounds = Bounds.OPTIONAL, type: () -> MetaClass): MetaFeature {
        return MetaReference(bounds, containment = false, transient = false, type = type)
    }

    protected fun <T> attribute(
        type: MetaDataType<T>,
        bounds: Bounds = Bounds.OPTIONAL,
        default: T? = null,
    ): MetaFeature {
        return MetaAttribute(bounds, type, default?.toString())
    }

    fun declare(name: String, feature: MetaFeature) {
        features[name] = feature
    }

    override fun create(): EClass {
        val eClass = factory.createEClass()
        eClass.name = toString()
        eClass.isAbstract = this is AbstractMetaClass
        return eClass
    }

    fun link(eClass: EClass, resolve: (MetaClassifier, String) -> EClassifier) {
        supertypes.forEach {
            eClass.eSuperTypes += resolve(it, "the supertypes of $this") as EClass
        }
        features.forEach { (name, feature) ->
            val eFeature = when (feature) {
                is MetaReference -> {
                    val reference = factory.createEReference()
                    reference.isContainment = feature.containment
                    reference.isTransient = feature.transient
                    reference.eType = resolve(feature.type(), "$this.$name")
                    reference
                }
                is MetaAttribute -> {
                    val attribute = factory.createEAttribute()
                    attribute.eType = when (val type = feature.type) {
                        is EcoreDataType<*> -> type.eDataType
                        is MetaEnum<*> -> resolve(type, "$this.$name")
                    }
                    attribute.defaultValueLiteral = feature.default
                    attribute
                }
            }
            eFeature.name = name
            eFeature.lowerBound = feature.bounds.lower
            eFeature.upperBound = feature.bounds.upper
            eClass.eStructuralFeatures += eFeature
        }
    }

    override fun toString(): String {
        return javaClass.simpleName
    }
}

abstract class AbstractMetaClass(vararg supertypes: MetaClass) : MetaClass(*supertypes)

sealed class MetaFeature(val bounds: Bounds) {
    operator fun provideDelegate(owner: MetaClass, property: KProperty<*>): MetaFeature {
        owner.declare(property.name, this)
        return this
    }

    operator fun getValue(owner: MetaClass, property: KProperty<*>): MetaFeature {
        return this
    }
}

class MetaReference(
    bounds: Bounds,
    val containment: Boolean,
    val transient: Boolean,
    val type: () -> MetaClass,
) : MetaFeature(bounds)

class MetaAttribute(
    bounds: Bounds,
    val type: MetaDataType<*>,
    val default: String?,
) : MetaFeature(bounds)
