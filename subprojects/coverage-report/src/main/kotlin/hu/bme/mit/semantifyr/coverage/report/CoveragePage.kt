/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.Count
import hu.bme.mit.semantifyr.coverage.CoverageResult
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.Total
import kotlinx.html.FlowContent
import kotlinx.html.FlowOrPhrasingContent
import kotlinx.html.HEAD
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.button
import kotlinx.html.code
import kotlinx.html.details
import kotlinx.html.div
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
        ElementState.Undecided -> StateWords("undecided", "the recording leaves open how far")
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
        it.readText().replace("\r\n", "\n")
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
                +"Only $recorded of the ${result.cases} cases recorded ${time.wireName} coverage."
            }
        }
    }
    ul("chips") {
        for (group in report.gaps) {
            li {
                a("#${anchorOf(group)}") {
                    strong {
                        +"${group.count}"
                    }
                    +" ${group.kind.title.lowercase()}"
                }
            }
        }
    }
}

private fun headline(result: CoverageResult): String {
    val operations = result.totals.lastOrNull {
        it.kind == ElementKind.Operation
    } ?: return "The library has no operation"
    val reached = when (operations.time) {
        CoverageTime.Static -> "reach"
        CoverageTime.CompileTime -> "compile"
        CoverageTime.VerificationTime -> "run"
    }
    return "The tests $reached ${operations.count.covered} of ${operations.count.total} operations"
}

private fun subtitle(result: CoverageResult): String {
    return "${counted(result.cases, "case")} in ${counted(result.suites.size, "suite")}, library ${result.fingerprint.take(12)}"
}

private fun anchorOf(group: GapGroup): String {
    return group.kind.title.lowercase().replace(' ', '-')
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
                        +group.kind.title
                    }
                    span("count") {
                        +"${group.count}"
                    }
                    span("meaning") {
                        +group.kind.meaning
                    }
                }
                ul("gaps") {
                    for (item in group.items) {
                        li {
                            a("#${item.at.file}:${item.at.firstLine}") {
                                +"${item.at.file.substringBeforeLast(".")}:${item.at.firstLine}"
                            }
                            span {
                                lineNote(item.note)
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

private class CountRow(
    val name: String,
    val counts: List<Count?>,
    val detail: String? = null,
    val link: String? = null,
)

private fun FlowContent.totalsTables(result: CoverageResult) {
    val recorded = columns.map {
        "Operations ${it.title.lowercase()}"
    } + "Branches taken" + "Feature contents seen"
    section {
        h2 {
            +"Totals"
        }
        countTable(
            "What",
            columns.map {
                it.title
            },
            ElementKind.entries.map { kind ->
                CountRow(
                    plural(kind),
                    columns.map {
                        countOf(result.totals, kind, it.time)
                    },
                )
            } + CountRow("Feature pairs", listOf(null, result.featurePairs, null)) + CountRow("One step after another", listOf(null, null, result.steps)),
        )
        countTable(
            "Suite",
            recorded + "Feature pairs seen",
            result.suites.map {
                CountRow(it.name, partCounts(it.totals) + it.featurePairs, counted(it.cases, "case"))
            },
        )
        countTable(
            "File",
            recorded,
            result.files.map {
                CountRow(it.path, partCounts(it.totals), link = "#${it.path}")
            },
        )
    }
}

private fun partCounts(totals: List<Total>): List<Count?> {
    return columns.map {
        countOf(totals, ElementKind.Operation, it.time)
    } + countOf(totals, ElementKind.Branch) + countOf(totals, ElementKind.FeatureContent)
}

private fun countOf(
    totals: List<Total>,
    kind: ElementKind,
    time: CoverageTime? = null,
): Count? {
    return totals.filter {
        it.kind == kind && (time == null || it.time == time)
    }.map {
        it.count
    }.reduceOrNull(Count::plus)
}

private fun plural(kind: ElementKind): String {
    return when (kind) {
        ElementKind.Class -> "Classes"
        ElementKind.Feature -> "Features"
        ElementKind.Transition -> "Transitions"
        ElementKind.Property -> "Properties"
        ElementKind.Operation -> "Operations"
        ElementKind.FeatureContent -> "Feature contents"
        ElementKind.Branch -> "Branches"
    }
}

private fun FlowContent.countTable(
    heading: String,
    titles: List<String>,
    rows: List<CountRow>,
) {
    val shownRows = rows.filter {
        it.counts.any { count ->
            count != null
        }
    }
    val shownColumns = titles.indices.filter { index ->
        shownRows.any {
            it.counts[index] != null
        }
    }
    div("scroll") {
        table("totals") {
            thead {
                tr {
                    th {
                        +heading
                    }
                    for (index in shownColumns) {
                        th {
                            +titles[index]
                        }
                    }
                }
            }
            tbody {
                for (row in shownRows) {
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
                        for (index in shownColumns) {
                            td {
                                row.counts[index]?.let {
                                    meter(it)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FlowContent.meter(count: Count) {
    val style = if (count.covered + count.unknown < count.total) {
        "meter open"
    } else {
        "meter"
    }
    div(style) {
        span("figure") {
            strong {
                +"${count.covered}"
            }
            +" of ${count.total}"
            if (count.unknown > 0) {
                +", ${count.unknown} undecided"
            }
        }
        span("track") {
            span("fill") {
                attributes["style"] = "width:${count.covered * 100.0 / count.total}%"
            }
            if (count.unknown > 0) {
                span("fill unknown") {
                    attributes["style"] = "width:${count.unknown * 100.0 / count.total}%"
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

private fun classOf(state: ElementState): String {
    return when (state) {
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
    val style = if (line.state == null) {
        "line"
    } else {
        "line ${classOf(line.state)}"
    }
    div(style) {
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
