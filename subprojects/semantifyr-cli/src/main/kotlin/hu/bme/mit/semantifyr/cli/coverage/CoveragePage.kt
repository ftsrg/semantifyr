/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.coverage

import hu.bme.mit.semantifyr.coverage.CoverageResult
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.PairTotal
import hu.bme.mit.semantifyr.coverage.Total
import kotlinx.html.FlowContent
import kotlinx.html.FlowOrPhrasingContent
import kotlinx.html.HEAD
import kotlinx.html.TBODY
import kotlinx.html.TR
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.button
import kotlinx.html.code
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.footer
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.html
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.lang
import kotlinx.html.li
import kotlinx.html.main
import kotlinx.html.meta
import kotlinx.html.p
import kotlinx.html.script
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.stream.appendHTML
import kotlinx.html.strong
import kotlinx.html.style
import kotlinx.html.summary
import kotlinx.html.table
import kotlinx.html.tbody
import kotlinx.html.td
import kotlinx.html.th
import kotlinx.html.thead
import kotlinx.html.title
import kotlinx.html.tr
import kotlinx.html.ul
import kotlinx.html.unsafe
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
private class PageCase(
    val suite: String,
    val model: String,
    val name: String,
)

@Serializable
private class PageCases(
    val cases: List<PageCase>,
    val sets: List<List<Int>>,
)

private class Column(
    val title: String,
    val time: CoverageTime,
)

private val columns = listOf(
    Column("Reachable", CoverageTime.Static),
    Column("Compiled", CoverageTime.CompileTime),
    Column("Run", CoverageTime.VerificationTime),
)

private class StateWords(
    val label: String,
    val meaning: String,
)

private fun wordsOf(state: ElementState): StateWords {
    return when (state) {
        ElementState.NotReachable -> StateWords("not reachable", "no test uses it, and no call leads to it")
        ElementState.NotCompiled -> StateWords("reachable", "never compiled into a test")
        ElementState.NotRun -> StateWords("compiled", "never run")
        ElementState.Undecided -> StateWords("undecided", "time ran out")
        ElementState.Reachable -> StateWords("reachable", "nothing later was recorded")
        ElementState.Compiled -> StateWords("compiled", "all there is to a declaration or a property")
        ElementState.Run -> StateWords("run", "in some reachable state")
    }
}

fun coveragePage(
    report: CoverageReport,
    result: CoverageResult,
): String {
    val caseSets = CaseSets(report)
    return buildString {
        append("<!DOCTYPE html>\n")
        appendHTML(prettyPrint = false).html {
            lang = "en"
            head {
                pageHead()
            }
            body {
                unsafe {
                    +resource("marks.svg")
                }
                pageHeader()
                main {
                    overview(report, result)
                    gapGroups(report.gaps)
                    totalsTables(result)
                    legend(report)
                    for (file in report.files) {
                        sourceFile(file, caseSets)
                    }
                }
                script(type = "application/json") {
                    attributes["id"] = "cases"
                    unsafe {
                        +caseSets.json()
                    }
                }
                script {
                    unsafe {
                        +resource("page.js")
                    }
                }
            }
        }
    }
}

// lines with the same cases share one list, or the page would name every case on every line
private class CaseSets(
    report: CoverageReport,
) {
    private val cases = report.merged.cases

    private val indices = cases.withIndex().associate {
        it.value to it.index
    }

    private val sets = linkedMapOf<List<Int>, Int>()

    fun indexOf(reached: ReachingCases): Int {
        val set = reached.cases.map {
            indices.getValue(it)
        }
        return sets.getOrPut(set) {
            sets.size
        }
    }

    fun json(): String {
        val pageCases = PageCases(
            cases.map {
                PageCase(it.suite, it.coverage.model, it.coverage.name)
            },
            sets.keys.toList(),
        )
        return Json.encodeToString(pageCases).replace("<", "\\u003c")
    }
}

private fun HEAD.pageHead() {
    meta(charset = "utf-8")
    meta(name = "viewport", content = "width=device-width, initial-scale=1")
    title("Semantic library coverage")
    script {
        unsafe {
            +resource("theme.js")
        }
    }
    style {
        unsafe {
            +embeddedTokens()
            +resource("page.css")
        }
    }
}

private fun embeddedTokens(): String {
    val fontFace = Regex("""@font-face \{[^}]*url\("\./fonts/([^"]+)"\)[^}]*}\n""")
    return fontFace.replace(resource("look/tokens.css")) { face ->
        val font = face.groupValues[1]
        val bytes = CoverageReport::class.java.getResourceAsStream("/coverage/look/fonts/$font")?.use {
            it.readAllBytes()
        }
        if (bytes == null) {
            ""
        } else {
            face.value.replace("./fonts/$font", "data:font/woff2;base64,${Base64.getEncoder().encodeToString(bytes)}")
        }
    }
}

private fun resource(name: String): String {
    val stream = checkNotNull(CoverageReport::class.java.getResourceAsStream("/coverage/$name")) {
        "The launcher lacks its resource $name"
    }
    return stream.bufferedReader().use {
        it.readText()
    }
}

private fun FlowContent.pageHeader() {
    header("bar") {
        for (theme in listOf("light", "dark")) {
            val logo = Base64.getEncoder().encodeToString(resource("logo-full-$theme.svg").encodeToByteArray())
            img(alt = "Semantifyr", src = "data:image/svg+xml;base64,$logo", classes = "logo on-$theme")
        }
        span {
            +"Coverage"
        }
    }
}

private fun FlowContent.overview(
    report: CoverageReport,
    result: CoverageResult,
) {
    h1 {
        +headline(result)
    }
    p("subtitle") {
        +subtitle(result)
    }
    for (time in report.merged.times.drop(1)) {
        val recorded = report.merged.cases.count {
            time in it.coverage.covered
        }
        if (recorded < result.cases) {
            p("subtitle") {
                +"Only $recorded of the ${result.cases} cases recorded ${wordOf(time)}."
            }
        }
    }
    val counts = report.gaps.map {
        it to anchorOf(it)
    }
    ul("chips") {
        for ((group, anchor) in counts) {
            li {
                a("#$anchor") {
                    strong {
                        +"${group.count}"
                    }
                    +" ${group.title.lowercase()}"
                }
            }
        }
    }
}

fun headline(result: CoverageResult): String {
    val statements = result.totals.lastOrNull {
        it.kind == ElementKind.Statement
    } ?: return "The library has no statement"
    val reached = when (statements.time) {
        CoverageTime.Static -> "reach"
        CoverageTime.CompileTime -> "compile"
        CoverageTime.VerificationTime -> "run"
    }
    return "The tests $reached ${statements.covered} of ${statements.total} statements"
}

private fun subtitle(result: CoverageResult): String {
    return "${counted(result.cases, "case")} in ${counted(result.suites.size, "suite")}, library ${result.fingerprint.take(12)}"
}

private fun wordOf(time: CoverageTime): String {
    return when (time) {
        CoverageTime.Static -> "static coverage"
        CoverageTime.CompileTime -> "compile-time coverage"
        CoverageTime.VerificationTime -> "verification-time coverage"
    }
}

private fun anchorOf(group: GapGroup): String {
    return group.title.lowercase().replace(' ', '-')
}

private fun FlowContent.gapGroups(groups: List<GapGroup>) {
    section {
        h2 {
            +"Where the tests do not reach"
        }
        if (groups.isEmpty()) {
            p {
                +"Nowhere: every element is reached at every recorded time."
            }
        }
        for (group in groups) {
            details("group") {
                id = anchorOf(group)
                open = group.items.size <= 12
                summary {
                    strong {
                        +group.title
                    }
                    span("count") {
                        +"${group.count}"
                    }
                    span("meaning") {
                        +group.meaning
                    }
                }
                ul("gaps") {
                    for (item in group.items) {
                        li {
                            a("#${item.file}:${item.line}") {
                                +"${item.file.removeSuffix(".semantifyr")}:${item.line}"
                            }
                            span {
                                if (item.details.isEmpty()) {
                                    marked(item.text)
                                } else {
                                    lineNote(LineNote(item.text, item.details))
                                }
                                if (item.source != null) {
                                    code("source") {
                                        +item.source
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FlowContent.totalsTables(result: CoverageResult) {
    section {
        h2 {
            +"Totals"
        }
        div("scroll") {
            table("totals") {
                thead {
                    tr {
                        th {
                            +"What"
                        }
                        for (column in columns) {
                            th {
                                +column.title
                            }
                        }
                    }
                }
                tbody {
                    for (kind in ElementKind.entries) {
                        val totals = result.totals.filter {
                            it.kind == kind
                        }
                        if (totals.isNotEmpty()) {
                            kindRow(plural(kind), totals)
                        }
                    }
                    pairRow("Combinations of shapes", result.combinations, CoverageTime.CompileTime)
                    pairRow("One step after another", result.steps, CoverageTime.VerificationTime)
                }
            }
        }
        breakdown(
            "Suite",
            result.suites.map {
                BreakdownRow(it.name, null, counted(it.cases, "case"), it.totals, it.combinations)
            },
        )
        breakdown(
            "File",
            result.files.map {
                BreakdownRow(it.path, "#${it.path}", null, it.totals, null)
            },
        )
    }
}

private fun plural(kind: ElementKind): String {
    return when (kind) {
        ElementKind.Class -> "Classes"
        ElementKind.Feature -> "Features"
        ElementKind.Transition -> "Transitions"
        ElementKind.Property -> "Properties"
        ElementKind.Statement -> "Statements"
        ElementKind.Shape -> "Shapes of instances"
        ElementKind.Branch -> "Branches"
    }
}

private fun TBODY.kindRow(
    name: String,
    totals: List<Total>,
) {
    tr {
        th {
            +name
        }
        for (column in columns) {
            val total = totals.firstOrNull {
                it.time == column.time
            }
            td {
                if (total != null) {
                    meter(total.covered, total.unknown, total.total)
                }
            }
        }
    }
}

private fun TBODY.pairRow(
    name: String,
    pairs: PairTotal?,
    time: CoverageTime,
) {
    if (pairs == null) {
        return
    }
    tr {
        th {
            +name
        }
        for (column in columns) {
            td {
                if (column.time == time) {
                    meter(pairs.covered, pairs.unknown, pairs.total)
                }
            }
        }
    }
}

private class BreakdownRow(
    val name: String,
    val link: String?,
    val detail: String?,
    val totals: List<Total>,
    val combinations: PairTotal?,
)

private class BreakdownColumn(
    val title: String,
    val totalOf: (BreakdownRow) -> PairTotal?,
)

private fun BreakdownRow.totalOf(
    kind: ElementKind,
    time: CoverageTime?,
): PairTotal? {
    val found = totals.filter {
        it.kind == kind && (time == null || it.time == time)
    }
    if (found.isEmpty()) {
        return null
    }
    return PairTotal(
        found.sumOf {
            it.covered
        },
        found.sumOf {
            it.unknown
        },
        found.sumOf {
            it.total
        },
    )
}

private fun FlowContent.breakdown(
    title: String,
    rows: List<BreakdownRow>,
) {
    val possible = columns.map { column ->
        BreakdownColumn("Statements ${column.title.lowercase()}") {
            it.totalOf(ElementKind.Statement, column.time)
        }
    } + listOf(
        BreakdownColumn("Branches taken") {
            it.totalOf(ElementKind.Branch, null)
        },
        BreakdownColumn("Shapes seen") {
            it.totalOf(ElementKind.Shape, null)
        },
        BreakdownColumn("Combinations seen") {
            it.combinations
        },
    )
    val shown = possible.filter { column ->
        rows.any {
            column.totalOf(it) != null
        }
    }
    div("scroll") {
        table("breakdown") {
            thead {
                tr {
                    th {
                        +title
                    }
                    for (column in shown) {
                        th {
                            +column.title
                        }
                    }
                }
            }
            tbody {
                for (row in rows) {
                    tr {
                        th {
                            if (row.link == null) {
                                +row.name
                            } else {
                                a(row.link) {
                                    +row.name
                                }
                            }
                            if (row.detail != null) {
                                span("detail") {
                                    +row.detail
                                }
                            }
                        }
                        for (column in shown) {
                            td {
                                val total = column.totalOf(row)
                                if (total != null) {
                                    meter(total.covered, total.unknown, total.total)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FlowContent.meter(
    covered: Int,
    unknown: Int,
    total: Int,
) {
    val missing = total - covered - unknown
    div(if (missing > 0) "meter open" else "meter") {
        span("figure") {
            strong {
                +"$covered"
            }
            +" of $total"
            if (unknown > 0) {
                +", $unknown undecided"
            }
        }
        span("track") {
            span("fill") {
                attributes["style"] = "width:${covered * 100.0 / total}%"
            }
            if (unknown > 0) {
                span("fill unknown") {
                    attributes["style"] = "width:${unknown * 100.0 / total}%"
                }
            }
        }
    }
}

private fun FlowContent.legend(report: CoverageReport) {
    val present = report.files.flatMap { file ->
        file.lines.mapNotNull {
            it.state
        }
    }.toSortedSet().reversed()
    section {
        h2 {
            +"The library"
        }
        p("subtitle") {
            +"The number beside a line counts the cases that reach it, and opens their names."
        }
        ul("legend") {
            for (state in present) {
                val words = wordsOf(state)
                li(classOf(state)) {
                    mark(state)
                    strong {
                        +words.label
                    }
                    span {
                        +words.meaning
                    }
                }
            }
        }
    }
}

private fun classOf(state: ElementState?): String {
    return when (state) {
        null -> "plain"
        ElementState.NotReachable -> "not-reachable"
        ElementState.NotCompiled -> "not-compiled"
        ElementState.NotRun -> "not-run"
        ElementState.Undecided -> "undecided"
        ElementState.Reachable -> "reachable"
        ElementState.Compiled -> "compiled"
        ElementState.Run -> "run"
    }
}

private fun FlowOrPhrasingContent.mark(state: ElementState) {
    val words = wordsOf(state)
    span("mark") {
        title = "${words.label}, ${words.meaning}"
        unsafe {
            +"""<svg role="img" aria-label="${words.label}"><use href="#mark-${classOf(state)}"/></svg>"""
        }
    }
}

private fun FlowContent.sourceFile(
    file: SourceFile,
    caseSets: CaseSets,
) {
    details("file") {
        id = file.path
        open = true
        summary {
            strong {
                +file.path
            }
            val gaps = file.lines.count {
                it.state?.isGap == true
            }
            if (gaps > 0) {
                span("count") {
                    +"${counted(gaps, "line")} not fully reached"
                }
            }
        }
        div("source") {
            for (line in file.lines) {
                sourceLine(file.path, line, caseSets)
            }
        }
    }
}

private fun FlowContent.sourceLine(
    path: String,
    line: SourceLine,
    caseSets: CaseSets,
) {
    div("line ${classOf(line.state)}") {
        id = "$path:${line.number}"
        a("#$path:${line.number}", classes = "number") {
            +"${line.number}"
        }
        if (line.state == null) {
            span("mark") {}
        } else {
            mark(line.state)
        }
        val reachedBy = line.reachedBy
        if (reachedBy == null) {
            span("cases") {}
        } else {
            button(classes = "cases") {
                val words = "${reachedBy.verb} by ${counted(reachedBy.cases.size, "case")}"
                title = words
                attributes["aria-label"] = words
                attributes["aria-expanded"] = "false"
                attributes["data-set"] = "${caseSets.indexOf(reachedBy)}"
                +"${reachedBy.cases.size}"
            }
        }
        code("text") {
            +line.text
        }
        for (note in line.notes) {
            div("note") {
                lineNote(note)
            }
        }
    }
}

private fun FlowContent.lineNote(note: LineNote) {
    if (note.details.isEmpty()) {
        marked(note.summary)
        return
    }
    details {
        open = note.details.size == 1
        summary {
            marked(note.summary)
        }
        ul {
            for (detail in note.details) {
                li {
                    marked(detail)
                }
            }
        }
    }
}

private fun FlowOrPhrasingContent.marked(text: String) {
    text.split('`').forEachIndexed { index, part ->
        if (index % 2 == 1) {
            code {
                +part
            }
        } else {
            +part
        }
    }
}
