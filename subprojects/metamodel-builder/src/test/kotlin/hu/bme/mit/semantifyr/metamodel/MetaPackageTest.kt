/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

@file:Suppress("unused")

package hu.bme.mit.semantifyr.metamodel

import hu.bme.mit.semantifyr.metamodel.Bounds.MANY
import hu.bme.mit.semantifyr.metamodel.Bounds.ONE
import hu.bme.mit.semantifyr.metamodel.Bounds.ONE_OR_MORE
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.eclipse.emf.codegen.ecore.genmodel.GenModelPackage
import org.eclipse.emf.ecore.EAttribute
import org.eclipse.emf.ecore.EClass
import org.eclipse.emf.ecore.EEnum
import org.eclipse.emf.ecore.EReference
import org.eclipse.emf.ecore.ETypedElement
import org.eclipse.emf.ecore.EcorePackage
import org.eclipse.emf.ecore.util.EcoreUtil
import org.junit.jupiter.api.Test

object Shapes : MetaPackage(
    name = "shapes",
    nsUri = "http://example.org/shapes",
    basePackage = "org.example",
    complianceLevel = "17.0",
) {
    object Shape : AbstractMetaClass() {
        val name by attribute(EString, ONE)
    }

    object Circle : MetaClass(Shape) {
        val radius by attribute(EDouble, default = 1.0)
        val color by attribute(Color, ONE)
    }

    object Drawing : MetaClass() {
        val shapes by contains(MANY) { Shape }
        val draft by contains(transient = true) { Shape }
        val focus by refers { Shape }
        val layers by attribute(EInt, ONE_OR_MORE)
        val visible by attribute(EBoolean, ONE, default = true)
    }

    enum class Color {
        RED,
        GREEN,
        ;

        companion object : MetaEnum<Color>(entries)
    }

    enum class Weight(val grams: Int) {
        LIGHT(10),
        HEAVY(500),
        ;

        companion object : MetaEnum<Weight>(entries, { it.grams })
    }
}

object Stray : MetaClass()

object Leaking : MetaPackage("leaking", "http://example.org/leaking", "org.example", "17.0") {
    object Holder : MetaClass() {
        val stray by refers { Stray }
    }
}

object Loose : MetaPackage("loose", "http://example.org/loose", "org.example", "17.0") {
    class NotAClassifier
}

object Clashing : MetaPackage("clashing", "http://example.org/clashing", "org.example", "17.0") {
    object Parent : MetaClass() {
        val name by attribute(EString)
    }

    object Child : MetaClass(Parent) {
        val name by attribute(EString)
    }
}

class MetaPackageTest {
    private val shapes = Shapes.toEPackage()

    private fun eClass(name: String): EClass {
        return shapes.getEClassifier(name) as EClass
    }

    @Test
    fun `a package names itself and takes its nested classes and enums as classifiers in name order`() {
        assertThat(shapes.name).isEqualTo("shapes")
        assertThat(shapes.nsURI).isEqualTo("http://example.org/shapes")
        assertThat(shapes.nsPrefix).isEqualTo("shapes")
        assertThat(EcoreUtil.getAnnotation(shapes, GenModelPackage.eNS_URI, "basePackage")).isEqualTo("org.example")
        assertThat(EcoreUtil.getAnnotation(shapes, GenModelPackage.eNS_URI, "complianceLevel")).isEqualTo("17.0")
        assertThat(
            shapes.eClassifiers.map {
                it.name
            },
        ).containsExactly("Circle", "Color", "Drawing", "Shape", "Weight")
    }

    @Test
    fun `an abstract class is abstract and a class extends its supertypes`() {
        assertThat(eClass("Shape").isAbstract).isTrue()
        assertThat(eClass("Circle").isAbstract).isFalse()
        assertThat(eClass("Circle").eSuperTypes).containsExactly(eClass("Shape"))
    }

    @Test
    fun `contains and refers give a containment and a plain reference to the class they name`() {
        val shapesReference = eClass("Drawing").getEStructuralFeature("shapes") as EReference
        val focus = eClass("Drawing").getEStructuralFeature("focus") as EReference

        assertThat(shapesReference.isContainment).isTrue()
        assertThat(shapesReference.eType).isEqualTo(eClass("Shape"))
        assertThat(focus.isContainment).isFalse()
        assertThat(focus.eType).isEqualTo(eClass("Shape"))
    }

    @Test
    fun `a containment marked transient is transient, and the others are not`() {
        assertThat(eClass("Drawing").getEStructuralFeature("draft").isTransient).isTrue()
        assertThat(eClass("Drawing").getEStructuralFeature("shapes").isTransient).isFalse()
    }

    @Test
    fun `a feature takes its bounds`() {
        val drawing = eClass("Drawing")

        assertThat(drawing.getEStructuralFeature("shapes").lowerBound).isEqualTo(0)
        assertThat(drawing.getEStructuralFeature("shapes").upperBound).isEqualTo(ETypedElement.UNBOUNDED_MULTIPLICITY)
        assertThat(drawing.getEStructuralFeature("focus").lowerBound).isEqualTo(0)
        assertThat(drawing.getEStructuralFeature("focus").upperBound).isEqualTo(1)
        assertThat(drawing.getEStructuralFeature("layers").lowerBound).isEqualTo(1)
        assertThat(drawing.getEStructuralFeature("layers").upperBound).isEqualTo(ETypedElement.UNBOUNDED_MULTIPLICITY)
        assertThat(drawing.getEStructuralFeature("visible").lowerBound).isEqualTo(1)
        assertThat(drawing.getEStructuralFeature("visible").upperBound).isEqualTo(1)
    }

    @Test
    fun `an attribute is typed by its Ecore data type or by the package's enum, with its default as a literal`() {
        val radius = eClass("Circle").getEStructuralFeature("radius") as EAttribute
        val color = eClass("Circle").getEStructuralFeature("color") as EAttribute
        val visible = eClass("Drawing").getEStructuralFeature("visible") as EAttribute

        assertThat(radius.eType).isEqualTo(EcorePackage.Literals.EDOUBLE)
        assertThat(radius.defaultValueLiteral).isEqualTo("1.0")
        assertThat(color.eType).isEqualTo(shapes.getEClassifier("Color"))
        assertThat(color.defaultValueLiteral).isNull()
        assertThat(visible.eType).isEqualTo(EcorePackage.Literals.EBOOLEAN)
        assertThat(visible.defaultValueLiteral).isEqualTo("true")
    }

    @Test
    fun `an enum's literals take their ordinals, or the values the enum gives`() {
        val color = shapes.getEClassifier("Color") as EEnum
        val weight = shapes.getEClassifier("Weight") as EEnum

        assertThat(
            color.eLiterals.map {
                it.name to it.value
            },
        ).containsExactly("RED" to 0, "GREEN" to 1)
        assertThat(
            weight.eLiterals.map {
                it.name to it.value
            },
        ).containsExactly("LIGHT" to 10, "HEAVY" to 500)
    }

    @Test
    fun `a reference to a class outside the package fails`() {
        assertThatThrownBy {
            Leaking.toEPackage()
        }.hasMessage("Stray in Holder.stray is not nested in leaking")
    }

    @Test
    fun `a nested class that is no classifier fails`() {
        assertThatThrownBy {
            Loose.toEPackage()
        }.hasMessage("NotAClassifier in loose is neither a MetaClass object nor an enum with a MetaEnum companion")
    }

    @Test
    fun `a package that Ecore rejects fails, naming the element at fault`() {
        assertThatThrownBy {
            Clashing.toEPackage()
        }.hasMessageStartingWith("Child")
    }
}
