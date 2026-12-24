/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.coverage

import hu.bme.mit.semantifyr.coverage.CaseCoverage
import hu.bme.mit.semantifyr.coverage.Combination
import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.Library
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.Step
import hu.bme.mit.semantifyr.coverage.StepCoverage
import hu.bme.mit.semantifyr.coverage.libraryFileOf
import hu.bme.mit.semantifyr.coverage.libraryOf
import kotlin.io.path.Path
import kotlin.io.path.readLines

val machineLibrary = Path("src/test/resources/hu/bme/mit/semantifyr/cli/coverage/machines")

private const val MACHINES = "Machines.semantifyr"
private const val TRIGGERS = "Triggers.semantifyr"

private val sources = listOf(MACHINES, TRIGGERS).associateWith {
    machineLibrary.resolve(it).readLines()
}

private class ElementList {
    val elements = mutableListOf<LibraryElement>()

    // the element spans from the line holding the text, counted after the one before it, to the line that closes it
    fun add(
        id: String,
        kind: ElementKind,
        file: String,
        text: String,
        owner: String? = null,
        name: String = id.substringAfterLast("."),
        notMeasured: String? = null,
        shapes: List<String> = emptyList(),
    ) {
        val lines = sources.getValue(file)
        val from = owner?.let {
            element(it).firstLine
        } ?: 1
        val first = (from..lines.size).first {
            text in lines[it - 1]
        }
        val indentation = lines[first - 1].takeWhile {
            it == ' '
        }
        val last = if (lines[first - 1].endsWith("{")) {
            (first..lines.size).first {
                lines[it - 1] == "$indentation}"
            }
        } else {
            first
        }
        elements += LibraryElement(id, kind, name, file, first, last, owner, notMeasured = notMeasured, shapes = shapes)
    }

    fun shapes(owner: String, vararg names: String) {
        val feature = element(owner)
        names.mapTo(elements) {
            LibraryElement("$owner=$it", ElementKind.Shape, it, feature.file, feature.firstLine, feature.firstLine, owner, CoverageTime.CompileTime)
        }
    }

    fun branches(
        owner: String,
        decidedAt: CoverageTime,
        vararg names: String,
    ) {
        val statement = element(owner)
        names.mapTo(elements) {
            LibraryElement("$owner/$it", ElementKind.Branch, it, statement.file, statement.firstLine, statement.firstLine, owner, decidedAt)
        }
    }

    private fun element(id: String): LibraryElement {
        return elements.single {
            it.id == id
        }
    }
}

val machineElements: List<LibraryElement> = ElementList().apply {
    val machineShapes = listOf("Machine.states=one", "Machine.states=several", "Machine.transitions=none", "Machine.transitions=one", "Machine.transitions=several")
    val transitionShapes = listOf("Transition.trigger=absent", "Transition.trigger=Signal", "Transition.trigger=Timer", "Transition.trigger=Counter", "Transition.guard=default", "Transition.guard=written", "Transition.guard=ClosedGuard")

    add("State", ElementKind.Class, MACHINES, "class State {")
    add("State.machine", ElementKind.Feature, MACHINES, "container machine", "State")
    add("State.isActive", ElementKind.Property, MACHINES, "prop isActive", "State")

    add("Machine", ElementKind.Class, MACHINES, "class Machine {", shapes = machineShapes)
    add("Machine.states", ElementKind.Feature, MACHINES, "contains states", "Machine")
    shapes("Machine.states", "one", "several")
    add("Machine.transitions", ElementKind.Feature, MACHINES, "contains transitions", "Machine")
    shapes("Machine.transitions", "none", "one", "several")
    add("Machine.initial", ElementKind.Feature, MACHINES, "refers initial", "Machine")
    add("Machine.active", ElementKind.Feature, MACHINES, "var active", "Machine")
    add("Machine.init", ElementKind.Transition, MACHINES, "redefine init", "Machine")
    add("Machine.init:1", ElementKind.Statement, MACHINES, "active := initial", "Machine.init")
    add("Machine.init:2", ElementKind.Statement, MACHINES, "inline for (", "Machine.init")
    branches("Machine.init:2", CoverageTime.CompileTime, "none", "one", "several")
    add("Machine.init:3", ElementKind.Statement, MACHINES, "inline transition.trigger", "Machine.init:2")
    add("Machine.main", ElementKind.Transition, MACHINES, "redefine tran {", "Machine")
    add("Machine.main:1", ElementKind.Statement, MACHINES, "inline for choice", "Machine.main")
    add("Machine.main:2", ElementKind.Statement, MACHINES, "inline transition.fire()", "Machine.main:1")
    add("Machine.main:3", ElementKind.Statement, MACHINES, "inline idle()", "Machine.main:1")
    add("Machine.idle", ElementKind.Transition, MACHINES, "tran idle()", "Machine")
    add("Machine.complete", ElementKind.Transition, MACHINES, "tran complete()", "Machine")
    add("Machine.complete:1", ElementKind.Statement, MACHINES, "assume(active", "Machine.complete")
    add("Machine.complete:2", ElementKind.Statement, MACHINES, "active := nothing", "Machine.complete")

    add("Transition", ElementKind.Class, MACHINES, "class Transition {", shapes = transitionShapes)
    add("Transition.machine", ElementKind.Feature, MACHINES, "container machine", "Transition")
    add("Transition.from", ElementKind.Feature, MACHINES, "refers from", "Transition")
    add("Transition.to", ElementKind.Feature, MACHINES, "refers to", "Transition")
    add("Transition.trigger", ElementKind.Feature, MACHINES, "contains trigger", "Transition")
    shapes("Transition.trigger", "absent", "Signal", "Timer", "Counter")
    add("Transition.guard", ElementKind.Feature, MACHINES, "contains guard", "Transition")
    shapes("Transition.guard", "default", "written", "ClosedGuard")
    add("Transition.isEnabled", ElementKind.Property, MACHINES, "prop isEnabled", "Transition")
    add("Transition.fire", ElementKind.Transition, MACHINES, "tran fire()", "Transition")
    add("Transition.fire:1", ElementKind.Statement, MACHINES, "assume(isEnabled", "Transition.fire")
    add("Transition.fire:2", ElementKind.Statement, MACHINES, "inline trigger?.consume", "Transition.fire")
    add("Transition.fire:3", ElementKind.Statement, MACHINES, "if (from != to)", "Transition.fire")
    branches("Transition.fire:3", CoverageTime.VerificationTime, "then", "else")
    add("Transition.fire:4", ElementKind.Statement, MACHINES, "machine.active := to", "Transition.fire:3")
    add("Transition.fire:5", ElementKind.Statement, MACHINES, "inline if (trigger", "Transition.fire")
    branches("Transition.fire:5", CoverageTime.CompileTime, "then", "else")
    add("Transition.fire:6", ElementKind.Statement, MACHINES, "inline trigger?.start", "Transition.fire:5")

    add("Guard", ElementKind.Class, MACHINES, "class Guard {")
    add("Guard.isOpen", ElementKind.Property, MACHINES, "prop isOpen", "Guard")
    add("ClosedGuard", ElementKind.Class, MACHINES, "class ClosedGuard")
    add("ClosedGuard.isOpen", ElementKind.Property, MACHINES, "redefine prop isOpen", "ClosedGuard")

    add("Trigger", ElementKind.Class, TRIGGERS, "abstract class Trigger", notMeasured = "abstract")
    add("Trigger.start", ElementKind.Transition, TRIGGERS, "abstract tran start", "Trigger", notMeasured = "abstract")
    add("Trigger.consume", ElementKind.Transition, TRIGGERS, "abstract tran consume", "Trigger", notMeasured = "abstract")
    add("Signal", ElementKind.Class, TRIGGERS, "class Signal")
    add("Signal.pending", ElementKind.Feature, TRIGGERS, "var pending", "Signal")
    add("Signal.start", ElementKind.Transition, TRIGGERS, "redefine tran start", "Signal")
    add("Signal.start:1", ElementKind.Statement, TRIGGERS, "havoc(pending)", "Signal.start")
    add("Signal.consume", ElementKind.Transition, TRIGGERS, "redefine tran consume", "Signal")
    add("Signal.consume:1", ElementKind.Statement, TRIGGERS, "assume(pending)", "Signal.consume")
    add("Signal.consume:2", ElementKind.Statement, TRIGGERS, "pending := false", "Signal.consume")
    add("Timer", ElementKind.Class, TRIGGERS, "class Timer")
    add("Timer.delay", ElementKind.Feature, TRIGGERS, "refers delay", "Timer")
    add("Timer.waited", ElementKind.Feature, TRIGGERS, "var waited", "Timer")
    add("Timer.start", ElementKind.Transition, TRIGGERS, "redefine tran start", "Timer")
    add("Timer.start:1", ElementKind.Statement, TRIGGERS, "waited := 0", "Timer.start")
    add("Timer.consume", ElementKind.Transition, TRIGGERS, "redefine tran consume", "Timer")
    add("Timer.consume:1", ElementKind.Statement, TRIGGERS, "choice {", "Timer.consume")
    branches("Timer.consume:1", CoverageTime.VerificationTime, "branch 1", "branch 2")
    add("Timer.consume:2", ElementKind.Statement, TRIGGERS, "assume(waited >= delay)", "Timer.consume:1")
    add("Timer.consume:3", ElementKind.Statement, TRIGGERS, "assume(waited >= delay + 10)", "Timer.consume:1")
    add("Timer.consume:4", ElementKind.Statement, TRIGGERS, "waited := 0", "Timer.consume:1")
    add("Counter", ElementKind.Class, TRIGGERS, "class Counter")
    add("Counter.count", ElementKind.Feature, TRIGGERS, "var count", "Counter")
    add("Counter.start", ElementKind.Transition, TRIGGERS, "redefine tran start", "Counter")
    add("Counter.start:1", ElementKind.Statement, TRIGGERS, "count := 0", "Counter.start")
    add("Counter.consume", ElementKind.Transition, TRIGGERS, "redefine tran consume", "Counter")
    add("Counter.consume:1", ElementKind.Statement, TRIGGERS, "assume(count", "Counter.consume")
}.elements

val machines: Library = libraryOf(
    sources.keys.map {
        libraryFileOf(machineLibrary, machineLibrary.resolve(it))
    },
    machineElements,
)

private val usedByEveryCase = machineElements.filter { element ->
    val classes = listOf("State", "Machine", "Transition", "Guard")
    element.countsAt(CoverageTime.Static) && classes.any {
        element.id == it || element.id.startsWith("$it.")
    } && !element.id.startsWith("Machine.complete")
}.map {
    it.id
}.toSet()

private fun ofClass(name: String): Set<String> {
    return machineElements.filter {
        it.countsAt(CoverageTime.Static) && (it.id == name || it.id.startsWith("$name."))
    }.map {
        it.id
    }.toSet()
}

private fun caseOf(
    name: String,
    model: String,
    trigger: String?,
    guard: String,
    states: String,
    transitions: String,
    notRun: Set<String> = emptySet(),
    unknown: Set<String> = emptySet(),
    steps: StepCoverage? = null,
): CoverageFile {
    val triggerClasses = if (trigger == null) {
        setOf("Signal", "Timer", "Counter").flatMap(::ofClass)
    } else {
        ofClass(trigger) + ofClass("Signal")
    }
    val static = usedByEveryCase + triggerClasses
    val withoutTrigger = setOf("Machine.init:3", "Transition.fire:2", "Transition.fire:6")
    val shapes = setOf(
        "Transition.trigger=${trigger ?: "absent"}",
        "Transition.guard=$guard",
        "Machine.states=$states",
        "Machine.transitions=$transitions",
    )
    val ways = setOf(
        "Machine.init:2/$transitions",
        if (trigger == null) "Transition.fire:5/else" else "Transition.fire:5/then",
    )
    val constructs = usedByEveryCase + trigger?.let(::ofClass).orEmpty() - if (trigger == null) withoutTrigger else emptySet()
    val compiled = constructs + shapes + ways
    val run = constructs.filterTo(mutableSetOf()) { id ->
        machineElements.single { it.id == id }.countsAt(CoverageTime.VerificationTime)
    } - notRun - unknown
    val branches = setOf("Transition.fire:3/then") + if (trigger == "Timer") setOf("Timer.consume:1/branch 1") else emptySet()
    return CoverageFile(
        machines,
        CaseCoverage(
            "machines::tests::$name",
            model,
            mapOf(
                CoverageTime.Static to static,
                CoverageTime.CompileTime to compiled,
                CoverageTime.VerificationTime to run + branches,
            ),
            unknown,
            setOf(
                Combination.of("Transition.trigger=${trigger ?: "absent"}", "Transition.guard=$guard"),
                Combination.of("Machine.states=$states", "Machine.transitions=$transitions"),
            ),
            steps,
        ),
    )
}

private val lateTimer = setOf("Timer.consume:3", "Timer.consume:4")

val unitCases = listOf(
    caseOf("SignalFires", "triggers.semantifyr", "Signal", "default", "several", "one"),
    caseOf(
        "TimerFiresAfterItsDelay",
        "triggers.semantifyr",
        "Timer",
        "default",
        "several",
        "one",
        notRun = lateTimer,
        steps = StepCoverage(
            possible = setOf(Step("Timer.consume:2", "Timer.start:1"), Step("Transition.fire:4", "Transition.fire:4")),
            covered = setOf(Step("Transition.fire:4", "Transition.fire:4")),
        ),
    ),
    caseOf("WrittenGuardBlocks", "guards.semantifyr", null, "written", "one", "several"),
)

val corpusCases = listOf(
    caseOf("CrossingOpens", "crossing.semantifyr", null, "default", "several", "several"),
    caseOf("CrossingClosesInTime", "crossing.semantifyr", "Timer", "default", "several", "several", notRun = setOf("Timer.consume:3"), unknown = setOf("Timer.consume:4", "Timer.consume:1/branch 2")),
)
