/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.verifier.discovery.ManifestCase
import hu.bme.mit.semantifyr.verifier.discovery.ManifestVerdict

const val SMALLEST_SIZE = 2

enum class ModelFamily(
    private val source: (size: Int) -> String,
) {
    Parts(::chainOfParts),
    Regions(::parallelRegions),
    Depth(::nestedStates),
    Time(::racingTimeouts),
    Data(::countingAttribute),
    ;

    fun model(size: Int): String {
        return source(size).trim().lines().joinToString("\n", postfix = "\n") {
            it.trimEnd()
        }
    }

    companion object {
        val cases = listOf(
            ManifestCase("Passing", ManifestVerdict.Passed),
            ManifestCase("Failing", ManifestVerdict.Failed),
        )
    }
}

private fun chainOfParts(size: Int): String {
    val parts = (1..size).joinToString("\n") {
        "    part part$it : Relay;"
    }
    val connections = (1..<size).joinToString("\n") {
        "    ${connection("part$it.next", "part${it + 1}.previous")}"
    }
    val everyPartEmpty = (1..size).joinToString(" and ") {
        "isStateActive(system.part$it.Behaviour.Empty)"
    }
    // a part needs a step to become empty, so the fullest chain holds an item in every second part
    val fullestChain = (size downTo 1 step 2).joinToString(" and ") {
        "isStateActive(system.part$it.Behaviour.Holding)"
    }
    return """
private import ScalarValues::Boolean;

item def Token;

port def Handover {
    out item token : Token;
}

part def Relay {
    attribute reached : Boolean := false;
    port previous : ~Handover;
    port next : Handover;

    exhibit state Behaviour {
        transition first start then Empty;

        state Empty;
        state Holding;

        transition first Empty accept : Token via previous do action { assign reached := true; send new Token() via next; } then Holding;
        transition first Holding then Empty;
    }
}

part def Chain {
    port entrance : ~Handover;

$parts

    bind entrance = part1.previous;
$connections
}
${verificationCases("Chain", passing = "not ($everyPartEmpty) or system.part1.reached == system.part$size.reached", failing = "not ($fullestChain)")}
"""
}

private fun connection(source: String, target: String): String {
    return "flow from $source to $target;"
}

private fun parallelRegions(size: Int): String {
    val items = (1..size).joinToString("\n") {
        "item def Item$it;"
    }
    val inputs = (1..size).joinToString("\n") {
        "    in item item$it : Item$it;"
    }
    val attributes = (1..size).joinToString("\n") {
        "    attribute arrived$it : Boolean := false;"
    }
    val regions = (1..size).joinToString("\n") {
        """
state region$it {
    transition first start then Waiting;

    state Waiting;
    state Done;

    transition first Waiting accept : Item$it via input do action { assign arrived$it := true; } then Done;
}
""".trim()
    }
    val everyRegionDone = (1..size).joinToString(" and ") {
        "isStateActive(system.Behaviour.region$it.Done)"
    }
    val everyItemArrived = (1..size).joinToString(" and ") {
        "system.arrived$it"
    }
    return """
private import ScalarValues::Boolean;

$items

port def Inputs {
$inputs
}

part def Regions {
$attributes
    port input : Inputs;

    exhibit state Behaviour parallel {
${regions.prependIndent("        ")}
    }
}
${verificationCasesAtEnd("Regions", end = everyRegionDone, result = "($everyItemArrived)")}
"""
}

private fun nestedStates(size: Int): String {
    val innermost = "isStateActive(system.Behaviour.${(1..size).joinToString(".") { "level$it" }})"
    return """
private import ScalarValues::Boolean;

part def Nested {
    attribute even : Boolean := true;

    exhibit state Behaviour {
${stepInto(1, size).prependIndent("        ")}
    }
}
${verificationCasesAtEnd("Nested", end = innermost, result = "system.even == ${size % 2 == 0}")}
"""
}

private fun stepInto(level: Int, size: Int): String {
    val inner = if (level == size) {
        ""
    } else {
        "\n\n${stepInto(level + 1, size).prependIndent("    ")}"
    }
    return """
transition first start then Waiting;

state Waiting;
state level$level {
    entry action { assign even := not even; }$inner
}

transition first Waiting then level$level;
""".trim()
}

private fun racingTimeouts(size: Int): String {
    return """
private import SI::s;

part def Whole {
    exhibit state Behaviour {
        transition first start then Waiting;

        state Waiting;
        state Done;

        transition first Waiting accept after $size [s] then Done;
    }
}

part def Split {
    exhibit state Behaviour {
        transition first start then Waiting;

        state Waiting;
        state LastSecond;
        state Done;

        transition first Waiting accept after ${size - 1} [s] then LastSecond;
        transition first LastSecond accept after 1 [s] then Done;
    }
}

part def Timeouts {
    part whole : Whole;
    part split : Split;
}
${verificationCases(
        "Timeouts",
        passing = "not (isStateActive(system.whole.Behaviour.Done) and isStateActive(system.split.Behaviour.Waiting))",
        failing = "not (isStateActive(system.split.Behaviour.Done) and isStateActive(system.whole.Behaviour.Waiting))",
    )}
"""
}

private fun countingAttribute(size: Int): String {
    return """
private import ScalarValues::Integer;

part def Counter {
    attribute count : Integer := 0;

    exhibit state Behaviour {
        transition first start then Counting;

        state Counting;
        state Done;

        transition first Counting if count < $size do action { assign count := count + 1; } then Counting;
        transition first Counting if count >= $size then Done;
    }
}
${verificationCasesAtEnd("Counter", end = "isStateActive(system.Behaviour.Done)", result = "system.count == $size")}
"""
}

private fun verificationCasesAtEnd(
    system: String,
    end: String,
    result: String,
): String {
    return verificationCases(system, passing = "not ($end) or $result", failing = "not ($end and $result)")
}

private fun verificationCases(
    system: String,
    passing: String,
    failing: String,
): String {
    return """
${verificationCase("Passing", system, passing)}

${verificationCase("Failing", system, failing)}
"""
}

private fun verificationCase(
    name: String,
    system: String,
    property: String,
): String {
    return """
verification def $name {
    subject system : $system;

    objective {
        verify requirement {
            require constraint {
                mustAlways($property)
            }
        }
    }
}
""".trim()
}
