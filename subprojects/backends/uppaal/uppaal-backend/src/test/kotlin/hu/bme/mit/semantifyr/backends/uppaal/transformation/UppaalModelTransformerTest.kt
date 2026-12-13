/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.transformation

import hu.bme.mit.semantifyr.backend.BackendUnsupportedException
import hu.bme.mit.semantifyr.backend.testModel
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalEdge
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalLocation
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalLocationKind
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalNta
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalVariableDecl
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class UppaalModelTransformerTest : UppaalTransformationTestBase() {

    private val colors = """
        package test::colors
        enum Color {
            Red,
            Green,
        }
    """

    private val paints = """
        package test::paints
        enum Color {
            Red,
            Blue,
        }
    """

    private val startToRunning = UppaalEdge("start", "running")

    private suspend fun nta(body: String): UppaalNta {
        return ntaOf("inlined oxsts of semantifyr::Anything\n${body.trimIndent()}")
    }

    private suspend fun ntaOf(model: String): UppaalNta {
        return withTransformer {
            it.buildNta(parse(model, colors, paints), UppaalEmissionContext())
        }
    }

    private suspend fun query(body: String): String {
        return withTransformer {
            it.transform(parse("inlined oxsts of semantifyr::Anything\n${body.trimIndent()}", colors, paints)).query
        }
    }

    private suspend fun edges(body: String): List<UppaalEdge> {
        return nta(body).templates.single().edges
    }

    @Test
    suspend fun `a model is one template with a committed start and a stable running location`() {
        val template = nta(
            """
                var counter : int := 0
                init {
                }
                tran {
                    counter := counter + 1
                }
                prop {
                    AG counter < 3
                }
            """,
        ).templates.single()

        assertThat(template.name).isEqualTo("Model")
        assertThat(template.initialLocationId).isEqualTo("start")
        assertThat(template.locations).containsExactly(
            UppaalLocation("start", "Start", UppaalLocationKind.Committed),
            UppaalLocation("running", "Running", UppaalLocationKind.Normal),
        )
        assertThat(template.edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "running", assignment = "counter = (counter + 1)"),
        )
    }

    @Test
    suspend fun `literals of one name in two enums declare apart`() {
        val declarations = nta(
            """
                var color : test::colors::Color := test::colors::Color::Red
                var paint : test::paints::Color := test::paints::Color::Red
                init {
                }
                tran {
                }
                prop {
                    AG color == test::colors::Color::Red
                }
            """,
        ).globalDeclarations

        assertThat(declarations.typedefs).containsExactly(
            "// enum test__colors__Color_t",
            "const int test__colors__Color_eRed = 0;",
            "const int test__colors__Color_eGreen = 1;",
            "// enum test__paints__Color_t",
            "const int test__paints__Color_eRed = 0;",
            "const int test__paints__Color_eBlue = 1;",
        )
        assertThat(declarations.variables).contains(
            UppaalVariableDecl("int", "color", "test__colors__Color_eRed"),
            UppaalVariableDecl("int", "paint", "test__paints__Color_eRed"),
        )
    }

    @Test
    suspend fun `an enum whose literals no variable holds is declared`() {
        val declarations = nta(
            """
                var counter : int := 0
                init {
                }
                tran {
                    assume(if test::colors::Color::Green == test::colors::Color::Green then counter < 2 else counter < 3)
                    counter := counter + 1
                }
                prop {
                    AG counter < 3
                }
            """,
        ).globalDeclarations

        assertThat(declarations.typedefs).containsExactly("// enum test__colors__Color_t", "const int test__colors__Color_eRed = 0;", "const int test__colors__Color_eGreen = 1;")
    }

    @Test
    suspend fun `variables are declared with their initializers`() {
        val declarations = nta(
            """
                var counter : int := 2
                var flag : bool := true
                var color : test::colors::Color := test::colors::Color::Green
                init {
                }
                tran {
                }
                prop {
                    AG true
                }
            """,
        ).globalDeclarations

        assertThat(declarations.typedefs).containsExactly("// enum test__colors__Color_t", "const int test__colors__Color_eRed = 0;", "const int test__colors__Color_eGreen = 1;")
        assertThat(declarations.variables).containsExactly(
            UppaalVariableDecl("int[2,2]", "counter", "2"),
            UppaalVariableDecl("bool", "flag", "true"),
            UppaalVariableDecl("int", "color", "test__colors__Color_eGreen"),
        )
    }

    @Test
    suspend fun `an integer is declared with its range when the analysis bounds it within 32 bits and with the 31-bit range otherwise`() {
        val declarations = ntaOf(testModel("integer_ranges.semantifyr")).globalDeclarations

        assertThat(declarations.variables).containsExactly(
            UppaalVariableDecl("int[0,3]", "bounded", "0"),
            UppaalVariableDecl("int[0,124999]", "large", "0"),
            UppaalVariableDecl("int[-1073741824,1073741823]", "huge", "1"),
            UppaalVariableDecl("int[-1073741824,1073741823]", "unbounded", "0"),
        )
    }

    @Test
    suspend fun `variables havoced in init start at any value of their type`() {
        val template = nta(
            """
                var counter : int := 0
                var flag : bool := false
                var color : test::colors::Color := test::colors::Color::Red
                init {
                    havoc(counter)
                    havoc(flag)
                    havoc(color)
                    counter := counter + 1
                }
                tran {
                }
                prop {
                    AG counter < 5
                }
            """,
        ).templates.single()

        assertThat(template.initialLocationId).isEqualTo("start")
        assertThat(template.edges).containsExactly(
            UppaalEdge("start", "loc_0", assignment = "counter = 0"),
            UppaalEdge("start", "loc_0", assignment = "counter = 1"),
            UppaalEdge("start", "loc_0", assignment = "counter = 4"),
            UppaalEdge("start", "loc_0", assignment = "counter = 5"),
            UppaalEdge("loc_0", "loc_1", select = "havoc_flag_0 : int[0, 1]", assignment = "flag = havoc_flag_0"),
            UppaalEdge("loc_1", "loc_2", select = "havoc_color_1 : int[0, 1]", assignment = "color = havoc_color_1"),
            UppaalEdge("loc_2", "running", assignment = "counter = (counter + 1)"),
            UppaalEdge("running", "running"),
        )
    }

    @Test
    suspend fun `a variable without an initializer is rejected`() {
        val exception = assertThrows<IllegalStateException> {
            nta(
                """
                    var counter : int
                    init {
                    }
                    tran {
                    }
                    prop {
                        AG counter < 5
                    }
                """,
            )
        }

        assertThat(exception.message).isEqualTo("Variable counter has no initializer")
    }

    @Test
    suspend fun `a local variable without an initializer is rejected`() {
        val exception = assertThrows<IllegalStateException> {
            nta(
                """
                    var counter : int := 0
                    init {
                    }
                    tran {
                        var delta : int
                        counter := delta
                    }
                    prop {
                        AG counter < 3
                    }
                """,
            )
        }

        assertThat(exception.message).isEqualTo("Local variable delta has no initializer")
    }

    @Test
    suspend fun `an assumption is an edge guard`() {
        val edges = edges(
            """
                var counter : int := 0
                init {
                }
                tran {
                    assume(counter < 3)
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(startToRunning, UppaalEdge("running", "running", guard = "(counter < 3)"))
    }

    @Test
    suspend fun `a sequence chains its steps through committed locations`() {
        val model = nta(
            """
                var counter : int := 0
                init {
                }
                tran {
                    assume(counter < 3)
                    counter := counter + 1
                }
                prop {
                    AG true
                }
            """,
        )

        val template = model.templates.single()
        assertThat(template.locations).contains(UppaalLocation("loc_0", "seq_loc_0", UppaalLocationKind.Committed))
        assertThat(template.edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", guard = "(counter < 3)"),
            UppaalEdge("loc_0", "running", assignment = "counter = (counter + 1)"),
        )
    }

    @Test
    suspend fun `a choice is an edge per branch between the same locations`() {
        val edges = edges(
            """
                var counter : int := 0
                init {
                }
                tran {
                    choice {
                        counter := 1
                    } or {
                    }
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "running", assignment = "counter = 1"),
            UppaalEdge("running", "running"),
        )
    }

    @Test
    suspend fun `an if guards its branches with the condition and its negation`() {
        val edges = edges(
            """
                var counter : int := 0
                init {
                }
                tran {
                    if (counter < 3) {
                        counter := 1
                    }
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", guard = "(counter < 3)"),
            UppaalEdge("loc_0", "running", assignment = "counter = 1"),
            UppaalEdge("running", "loc_1", guard = "!((counter < 3))"),
            UppaalEdge("loc_1", "running"),
        )
    }

    @Test
    suspend fun `an integer havoc is an edge per value the model compares against`() {
        val edges = edges(
            """
                var counter : int := 0
                init {
                }
                tran {
                    havoc(counter)
                }
                prop {
                    AG counter < 5
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "running", assignment = "counter = 0"),
            UppaalEdge("running", "running", assignment = "counter = 4"),
            UppaalEdge("running", "running", assignment = "counter = 5"),
        )
    }

    @Test
    suspend fun `boolean and enum havocs select over the domain`() {
        val edges = edges(
            """
                var flag : bool := false
                var color : test::colors::Color := test::colors::Color::Red
                init {
                }
                tran {
                    havoc(flag)
                    havoc(color)
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", select = "havoc_flag_0 : int[0, 1]", assignment = "flag = havoc_flag_0"),
            UppaalEdge("loc_0", "running", select = "havoc_color_1 : int[0, 1]", assignment = "color = havoc_color_1"),
        )
    }

    @Test
    suspend fun `a local variable is a global assigned by its declaration`() {
        val model = nta(
            """
                var counter : int := 0
                init {
                }
                tran {
                    var delta : int := 2
                    counter := counter + delta
                }
                prop {
                    AG true
                }
            """,
        )

        val local = model.globalDeclarations.variables.last()
        assertThat(local.name).matches("delta_l\\d+")
        assertThat(local.initialValue).isNull()
        assertThat(model.templates.single().edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", assignment = "${local.name} = 2"),
            UppaalEdge("loc_0", "running", assignment = "counter = (counter + ${local.name})"),
        )
    }

    @Test
    suspend fun `operators render in Uppaal syntax`() {
        val edges = ntaOf(testModel("operators.semantifyr")).templates.single().edges

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "running", assignment = "counter = (((counter + 1) - (2 * counter)) / 3)"),
            UppaalEdge("running", "running", assignment = "left = ((left && right) || !((left != right)))"),
            UppaalEdge("running", "running", guard = "((((((counter < 1) && (counter <= 2)) && (counter > (-3))) && (counter >= (-4))) && (counter == 0)) && (counter != 5))"),
            UppaalEdge("running", "running", assignment = "counter = (((counter < 3)) ? ((counter + 1)) : (0))"),
        )
    }

    @Test
    suspend fun `init branches leave start and transition branches loop on running`() {
        val edges = edges(
            """
                var counter : int := 0
                init {
                    counter := 1
                } or {
                    counter := 2
                }
                tran {
                    counter := 3
                } or {
                    counter := 4
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            UppaalEdge("start", "running", assignment = "counter = 1"),
            UppaalEdge("start", "running", assignment = "counter = 2"),
            UppaalEdge("running", "running", assignment = "counter = 3"),
            UppaalEdge("running", "running", assignment = "counter = 4"),
        )
    }

    @Test
    suspend fun `only the running location lets time pass between whole steps`() {
        val template = ntaOf(testModel("running_location.semantifyr")).templates.single()

        val stable = template.locations.filter {
            it.kind != UppaalLocationKind.Committed
        }
        assertThat(stable).containsExactly(UppaalLocation("running", "Running", UppaalLocationKind.Normal))
        val boundaries = template.locations.filter {
            it.name.endsWith("Start") || it.name.endsWith("Running")
        }
        assertThat(
            boundaries.map {
                it.id
            },
        ).containsExactly("start", "running")
    }

    @Test
    suspend fun `an AG property is an invariant over the running location`() {
        val query = query(
            """
                var counter : int := 0
                init {
                }
                tran {
                }
                prop {
                    AG counter == 5
                }
            """,
        )

        assertThat(query).isEqualTo("A[] (Model.Running imply ((counter == 5)))")
    }

    @Test
    suspend fun `an EF property is a reachability query over the running location`() {
        val query = query(
            """
                var color : test::colors::Color := test::colors::Color::Red
                init {
                }
                tran {
                }
                prop {
                    EF color == test::colors::Color::Green
                }
            """,
        )

        assertThat(query).isEqualTo("E<> (Model.Running and ((color == test__colors__Color_eGreen)))")
    }

    @Test
    suspend fun `a for stores its bounds once on entry and loops through committed locations up to the last value`() {
        val edges = edges(
            """
                var counter : int := 0
                var last : int := 2
                init {
                }
                tran {
                    for (index in 1..last) {
                        counter := index
                    }
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", guard = "1 <= last", assignment = "index_l0 = 1, index_l0_b = last"),
            UppaalEdge("running", "running", guard = "1 > last"),
            UppaalEdge("loc_0", "loc_1", assignment = "counter = index_l0"),
            UppaalEdge("loc_1", "loc_0", guard = "index_l0 < index_l0_b", assignment = "index_l0 = index_l0 + 1"),
            UppaalEdge("loc_1", "running", guard = "index_l0 >= index_l0_b"),
        )
    }

    @Test
    suspend fun `a for over an exclusive range stores one before its end as the last value`() {
        val edges = edges(
            """
                var counter : int := 0
                var end : int := 2
                init {
                }
                tran {
                    for (index in 0..<end) {
                        counter := index
                    }
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).contains(
            UppaalEdge("running", "loc_0", guard = "0 < end", assignment = "index_l0 = 0, index_l0_b = end - 1"),
            UppaalEdge("running", "running", guard = "0 >= end"),
        )
    }

    @Test
    suspend fun `a for's loop variable and bound are declared with the range of the loop variable`() {
        val declarations = nta(
            """
                var counter : int := 0
                var last : int := 2
                init {
                }
                tran {
                    for (index in 1..last) {
                        counter := index
                    }
                }
                prop {
                    AG true
                }
            """,
        ).globalDeclarations

        assertThat(declarations.variables).contains(
            UppaalVariableDecl("int[1,2]", "index_l0"),
            UppaalVariableDecl("int[1,2]", "index_l0_b"),
        )
    }

    private suspend fun unsupportedMessage(body: String): String? {
        return assertThrows<BackendUnsupportedException> {
            nta(body)
        }.message
    }

    @Test
    suspend fun `a real variable is not supported`() {
        val message = unsupportedMessage(
            """
                var ratio : real := 0.5
                init {
                }
                tran {
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(message).isEqualTo("Uppaal does not support variables of type real (ratio)")
    }

    @Test
    suspend fun `a clock is reset only to zero`() {
        val message = unsupportedMessage(
            """
                var elapsed : clock := 0
                init {
                }
                tran {
                    elapsed := 5
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(message).isEqualTo("Uppaal resets clock elapsed only to 0")
    }

    @Test
    suspend fun `a clock is not reset to an expression`() {
        val message = unsupportedMessage(
            """
                var elapsed : clock := 0
                var counter : int := 0
                init {
                }
                tran {
                    elapsed := counter
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(message).isEqualTo("Uppaal resets clock elapsed only to 0")
    }

    @Test
    suspend fun `a clock is not havoced`() {
        val message = unsupportedMessage(
            """
                var elapsed : clock := 0
                init {
                }
                tran {
                    havoc(elapsed)
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(message).isEqualTo("Uppaal does not support havoc on clock elapsed")
    }

    @Test
    suspend fun `a clock is declared as a clock`() {
        val declarations = nta(
            """
                var elapsed : clock := 0
                init {
                }
                tran {
                }
                prop {
                    AG true
                }
            """,
        ).globalDeclarations

        assertThat(declarations.variables).containsExactly(UppaalVariableDecl("clock", "elapsed"))
    }

    @Test
    suspend fun `a clock reset enters a location of its own`() {
        val edges = edges(
            """
                var elapsed : clock := 0
                init {
                }
                tran {
                    elapsed := 0
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", assignment = "elapsed = 0"),
            UppaalEdge("loc_0", "running"),
        )
    }

    @Test
    suspend fun `a clock test is a guard into a location of its own`() {
        val edges = edges(
            """
                var elapsed : clock := 0
                var counter : int := 0
                init {
                }
                tran {
                    assume(counter < 3 && elapsed < 5)
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(edges).containsExactly(
            startToRunning,
            UppaalEdge("running", "loc_0", guard = "(counter < 3) && elapsed < 5"),
            UppaalEdge("loc_0", "running"),
        )
    }

    @Test
    suspend fun `a negated clock test is the opposite bound and a disequality two strict ones`() {
        val edges = edges(
            """
                var elapsed : clock := 0
                init {
                }
                tran {
                    assume(!(5 >= elapsed))
                    assume(elapsed != 2)
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(
            edges.mapNotNull {
                it.guard
            },
        ).containsExactly(
            "elapsed > 5",
            "elapsed < 2",
            "elapsed > 2",
        )
    }

    @Test
    suspend fun `a disjunction over clocks is a guard per disjunct`() {
        val edges = edges(
            """
                var elapsed : clock := 0
                var flag : bool := false
                init {
                }
                tran {
                    assume(elapsed <= 1 || (flag && elapsed >= 3))
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(
            edges.mapNotNull {
                it.guard
            },
        ).containsExactly(
            "elapsed <= 1",
            "flag && elapsed >= 3",
        )
    }

    @Test
    suspend fun `an if over a clock guards its else branch with the negated clock test`() {
        val edges = edges(
            """
                var elapsed : clock := 0
                var late : bool := false
                init {
                }
                tran {
                    if (elapsed <= 4) {
                        late := false
                    } else {
                        late := true
                    }
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(
            edges.mapNotNull {
                it.guard
            },
        ).containsExactly(
            "elapsed <= 4",
            "elapsed > 4",
        )
    }

    @Test
    suspend fun `a clock read through a variable holding an instance tests each candidate's clock under its guard`() {
        val edges = edges(
            """
                var first : clock := 0
                var second : clock := 0
                var holder : int := 0
                init {
                }
                tran {
                    assume((if holder == 0 then first else second) <= 5)
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(
            edges.mapNotNull {
                it.guard
            },
        ).containsExactly(
            "(holder == 0) && first <= 5",
            "!((holder == 0)) && second <= 5",
        )
    }

    @Test
    suspend fun `clock edges are named by the location they enter`() {
        val clockEdges = withTransformer {
            it.transform(
                parse(
                    """
                        inlined oxsts of semantifyr::Anything
                        var elapsed : clock := 0
                        init {
                        }
                        tran {
                            assume(elapsed >= 2)
                            elapsed := 0
                        }
                        prop {
                            AG true
                        }
                    """.trimIndent(),
                ),
            ).clockEdges
        }

        assertThat(clockEdges.keys).containsExactly("clock_loc_1", "clock_loc_2")
        assertThat(
            (clockEdges.getValue("clock_loc_1") as UppaalClockEdge.Test).clockAtoms.map {
                "${it.clock.name} ${it.op.symbol} ${it.bound}"
            },
        ).containsExactly("elapsed >= 2")
        assertThat((clockEdges.getValue("clock_loc_2") as UppaalClockEdge.Reset).clock.name).isEqualTo("elapsed")
    }
}
