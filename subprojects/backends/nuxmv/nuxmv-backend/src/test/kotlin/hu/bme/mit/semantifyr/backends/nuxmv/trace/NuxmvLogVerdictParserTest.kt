/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.nuxmv.trace

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class NuxmvLogVerdictParserTest {

    private val parser = NuxmvLogVerdictParser()

    @Test
    fun `invariant followed by 'is true' on same line yields True`() {
        val verdict = parser.parse(sequenceOf("-- invariant (x = 5) is true"))
        assertThat(verdict).isEqualTo(NuxmvVerdict.True)
    }

    @Test
    fun `invariant followed by 'is false' on same line yields False`() {
        val verdict = parser.parse(sequenceOf("-- invariant (x = 5) is false"))
        assertThat(verdict).isEqualTo(NuxmvVerdict.False)
    }

    @Test
    fun `specification block opens then 'is true' on a later line yields True`() {
        val verdict = parser.parse(
            sequenceOf(
                "-- specification AG p",
                "  is true",
            ),
        )
        assertThat(verdict).isEqualTo(NuxmvVerdict.True)
    }

    @Test
    fun `lines outside any block do not produce a verdict`() {
        val verdict = parser.parse(
            sequenceOf(
                "Trace Type: Counterexample",
                "  noise that ends with is true",
            ),
        )
        assertThat(verdict).isNull()
    }

    @Test
    fun `a bounded check that found neither a proof nor a counterexample yields null`() {
        val verdict = parser.parse(
            sequenceOf(
                "-- no proof or counterexample found with bound 0",
                "-- no proof or counterexample found with bound 1",
                "-- no proof or counterexample found with bound 10",
            ),
        )
        assertThat(verdict).isNull()
    }

    @Test
    fun `empty input yields null`() {
        assertThat(parser.parse(emptySequence())).isNull()
    }

    @Test
    fun `case-insensitive match on opening line and trailing whitespace`() {
        val verdict = parser.parse(sequenceOf("-- INVARIANT (x = 5)  IS TRUE   "))
        assertThat(verdict).isEqualTo(NuxmvVerdict.True)
    }

    @Test
    fun `first decisive verdict wins`() {
        val verdict = parser.parse(
            sequenceOf(
                "-- invariant first is false",
                "-- invariant second is true",
            ),
        )
        assertThat(verdict).isEqualTo(NuxmvVerdict.False)
    }

    @Test
    fun `invert flips True and False`() {
        assertThat(NuxmvVerdict.True.invert()).isEqualTo(NuxmvVerdict.False)
        assertThat(NuxmvVerdict.False.invert()).isEqualTo(NuxmvVerdict.True)
    }

    @Test
    fun `a model nuXmv rejects names nuXmv's message`() {
        val rejection = parser.rejection(
            sequenceOf(
                "",
                "file /work/model.smv: line 6: at token \"TRANS\": syntax error",
                "aborting 'source commands.cmd'",
            ),
        )

        assertThat(rejection).isEqualTo("file /work/model.smv: line 6: at token \"TRANS\": syntax error")
    }

    @Test
    fun `a property nuXmv refuses names nuXmv's message`() {
        val rejection = parser.rejection(
            sequenceOf(
                "TYPE ERROR file /work/model.smv: line 6 : undefined identifier 'z'",
                "ERROR: Property \"z < 3 \" is not correct or not well typed.",
                "aborting 'source commands.cmd'",
            ),
        )

        assertThat(rejection).contains("undefined identifier 'z'", "is not correct or not well typed")
    }

    @Test
    fun `a BDD check of an unbounded integer names nuXmv's message`() {
        val rejection = parser.rejection(sequenceOf("file /work/model.smv: line 6: Impossible to build a BDD FSM with infinite precision variables"))

        assertThat(rejection).contains("Impossible to build a BDD FSM with infinite precision variables")
    }

    @Test
    fun `a check that ran has no rejection`() {
        val rejection = parser.rejection(
            sequenceOf(
                "*** Copyright (c) 2014-2024, Fondazione Bruno Kessler",
                "-- no proof or counterexample found with bound 10",
            ),
        )

        assertThat(rejection).isNull()
    }

    @Test
    fun `a command that aborts the script names nuXmv's message, not the usage after it`() {
        val failure = parser.failureLineOf(
            sequenceOf(
                "check_invar_ic3: unknown option Z",
                "usage: check_invar_ic3 [-h] [-d] [-i] ",
                "\t\t\t[-O 0|1|2] [-a 0|1|2] [-u <num>] [-g] [-m <num>] [-v <num>]",
                "   -k number\t\tSet the bound of IC3 to the given number",
                "aborting 'source commands.cmd'",
            ),
        )

        assertThat(failure).isEqualTo("check_invar_ic3: unknown option Z")
    }

    @Test
    fun `an error nuXmv prints on its standard output names nuXmv's message`() {
        val failure = parser.failureLineOf(
            sequenceOf(
                "-- no proof or counterexample found with bound 1",
                "-- invariant x < 4  is true",
                "Error: 3 is not a valid property index, must be in the range [0,0].",
            ),
        )

        assertThat(failure).isEqualTo("Error: 3 is not a valid property index, must be in the range [0,0].")
    }

    @Test
    fun `warnings before an abort are no failure`() {
        val failure = parser.failureLineOf(
            sequenceOf(
                "at line 3 CASE has no explicit default condition",
                "Warning: cannot assign value 4 to variable x",
                "aborting 'source commands.cmd'",
            ),
        )

        assertThat(failure).isNull()
    }

    @Test
    fun `a check that ran has no failure`() {
        val failure = parser.failureLineOf(
            sequenceOf(
                "WARNING: line: 24: case conditions are not exhaustive",
                "at line 25 CASE has no explicit default condition",
            ),
        )

        assertThat(failure).isNull()
    }

    @Test
    fun `running out of memory names nuXmv's message without its frame`() {
        val failure = parser.failureLineOf(
            sequenceOf(
                "",
                "##################################################",
                "### Out of memory allocating 8388640 bytes",
                "##################################################",
            ),
        )

        assertThat(failure).isEqualTo("Out of memory allocating 8388640 bytes")
    }
}
