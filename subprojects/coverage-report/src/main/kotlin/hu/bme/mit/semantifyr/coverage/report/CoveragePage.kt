/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.ClassCoverage
import hu.bme.mit.semantifyr.coverage.Count
import hu.bme.mit.semantifyr.coverage.CoverageState
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.PairedContents
import hu.bme.mit.semantifyr.coverage.Uncovered
import hu.bme.mit.semantifyr.coverage.classCoveragesOf
import kotlinx.html.FlowContent
import kotlinx.html.FlowOrPhrasingContent
import kotlinx.html.HEAD
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.br
import kotlinx.html.code
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.h3
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.hidden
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
import java.util.Base64

private const val TITLE = "Library Coverage"
private const val FIRST_PAGE = "library-coverage"

private class Page(
    val merged: MergedCoverage,
    val sources: Map<String, List<String>>,
) {
    val classes = classCoveragesOf(merged).sortedWith(
        compareByDescending<ClassCoverage> { coverage ->
            coverage.columns.sumOf {
                it.size
            }
        }.thenBy {
            it.declaration.name
        },
    )

    val words = ContentWords(merged)

    val source = SourceCoverage(merged)

    private val names = classes.groupingBy {
        it.declaration.name
    }.eachCount()

    fun nameOf(declaration: LibraryElement): String {
        return if (names.getValue(declaration.name) == 1) {
            declaration.name
        } else {
            declaration.id
        }
    }

    fun <T> remarkOf(uncovered: Uncovered<T>): String? {
        return when (uncovered.state) {
            CoverageState.Uncovered -> null
            CoverageState.Undecided -> UNDECIDED
            CoverageState.Covered -> suiteWords(merged.suites.zip(uncovered.stateInSuites).toMap())
        }
    }
}

fun suiteWords(states: Map<String, CoverageState>, openWord: String = CoverageState.Uncovered.name.lowercase()): String? {
    val words = listOf(CoverageState.Uncovered to openWord, CoverageState.Undecided to UNDECIDED).mapNotNull { (state, word) ->
        val suites = states.filterValues {
            it == state
        }.keys
        if (suites.isEmpty()) {
            null
        } else {
            "$word by ${joined(suites.toList(), "and")}"
        }
    }
    return words.joinToString().ifEmpty {
        null
    }
}

fun coveragePage(merged: MergedCoverage, sources: Map<String, List<String>>): String {
    val page = Page(merged, sources)
    return buildString {
        append("<!DOCTYPE html>\n")
        appendHTML(prettyPrint = false).html {
            lang = "en"
            head {
                pageHead()
            }
            body {
                pageHeader()
                main {
                    section {
                        id = FIRST_PAGE
                        firstPage(page)
                    }
                    for (coverage in page.classes) {
                        section {
                            id = coverage.declaration.id
                            hidden = true
                            classPage(page, coverage)
                        }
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

private fun HEAD.pageHead() {
    meta(charset = "utf-8")
    meta(name = "viewport", content = "width=device-width, initial-scale=1")
    title(TITLE)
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
        val bytes = ContentWords::class.java.getResourceAsStream("/coverage/look/fonts/$font")?.use {
            it.readAllBytes()
        }
        if (bytes == null) {
            ""
        } else {
            face.value.replace("./fonts/$font", "data:font/woff2;base64,${Base64.getEncoder().encodeToString(bytes)}")
        }
    }
}

fun resource(name: String): String {
    val stream = checkNotNull(ContentWords::class.java.getResourceAsStream("/coverage/$name")) {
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
            img(alt = "Semantifyr", src = "data:image/svg+xml;base64,$logo", classes = "on-$theme")
        }
        span {
            +TITLE
        }
    }
}

private fun FlowContent.firstPage(page: Page) {
    val (used, unused) = page.classes.partition {
        it.instances.covered + it.instances.unknown > 0
    }
    val (uncovered, covered) = used.partition { coverage ->
        coverage.columns.any {
            it.isNotEmpty()
        }
    }
    h1 {
        +TITLE
    }
    totals(page.merged)
    if (page.merged.suites.size > 1) {
        for (suite in page.merged.suites) {
            totals(page.merged.ofSuite(suite), "$suite: ")
        }
    }
    if (uncovered.isNotEmpty()) {
        h2 {
            +"Uncovered Classes"
        }
        uncoveredClasses(page, uncovered)
    }
    classNames(page, "Covered Classes", covered)
    classNames(page, "Classes Without Instances", unused)
}

private fun FlowContent.totals(coverage: MergedCoverage, prefix: String = "") {
    val operations = coverage.totals().lastOrNull {
        it.kind == ElementKind.Operation
    }?.count ?: Count(0, 0, 0)
    val undecided = if (operations.unknown > 0) {
        ", ${operations.unknown} $UNDECIDED"
    } else {
        ""
    }
    p("quiet") {
        +"$prefix${counted(coverage.cases.size, "case")}, ${operations.covered} of ${operations.total} operations covered$undecided"
    }
    val mutants = coverage.mutation?.count() ?: return
    val undecidedMutants = if (mutants.undecided > 0) {
        ", ${mutants.undecided} $UNDECIDED"
    } else {
        ""
    }
    p("quiet") {
        +"${prefix}Mutation coverage ${percentage(mutants.noticed, mutants.total)}, ${mutants.noticed} of ${mutants.total} mutants noticed$undecidedMutants"
        br
        +"${prefix}Test strength ${percentage(mutants.noticed, mutants.contained)}, ${mutants.noticed} of ${mutants.contained} contained mutants noticed"
    }
}

private fun percentage(part: Int, whole: Int): String {
    return if (whole == 0) {
        "0%"
    } else {
        "${part * 100 / whole}%"
    }
}

private fun FlowContent.classNames(
    page: Page,
    heading: String,
    classes: List<ClassCoverage>,
) {
    if (classes.isEmpty()) {
        return
    }
    h2 {
        +heading
    }
    p("quiet") {
        for ((index, coverage) in classes.withIndex()) {
            if (index > 0) {
                +when {
                    index < classes.lastIndex -> ", "
                    index == 1 -> " and "
                    else -> ", and "
                }
            }
            classLink(page, coverage)
        }
    }
}

private fun FlowOrPhrasingContent.classLink(page: Page, coverage: ClassCoverage) {
    a("#${coverage.declaration.id}") {
        code {
            +page.nameOf(coverage.declaration)
        }
    }
}

private fun FlowContent.uncoveredClasses(page: Page, classes: List<ClassCoverage>) {
    val suites = page.merged.suites
    val headings = listOf("Operations", "Branches", "Features", "Feature Pairs").map {
        "Uncovered" to it
    } + listOfNotNull(
        page.merged.mutation?.let {
            "Unnoticed" to "Mutants"
        },
    )
    div("scroll") {
        table {
            thead {
                tr {
                    th {
                        +"Class"
                    }
                    for ((word, noun) in headings) {
                        th(classes = "count") {
                            colSpan = "${suites.size}"
                            +word
                            br
                            +noun
                        }
                    }
                }
                if (suites.size > 1) {
                    tr {
                        th {}
                        repeat(headings.size) {
                            for (suite in suites) {
                                th(classes = "count") {
                                    +suite
                                }
                            }
                        }
                    }
                }
            }
            tbody {
                for (coverage in classes) {
                    tr {
                        td {
                            classLink(page, coverage)
                        }
                        for (column in coverage.columns) {
                            for (index in suites.indices) {
                                td("count") {
                                    counts(
                                        column.map {
                                            it.stateInSuites[index]
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FlowOrPhrasingContent.counts(states: List<CoverageState>) {
    val uncovered = states.count {
        it == CoverageState.Uncovered
    }
    val undecided = states.count {
        it == CoverageState.Undecided
    }
    if (uncovered > 0) {
        strong {
            +"$uncovered"
        }
    }
    if (undecided > 0 || uncovered == 0) {
        span("quiet") {
            +when {
                undecided == 0 -> "0"
                uncovered == 0 -> "$undecided $UNDECIDED"
                else -> ", $undecided $UNDECIDED"
            }
        }
    }
}

private fun FlowContent.classPage(page: Page, coverage: ClassCoverage) {
    val instances = coverage.instances
    a("#$FIRST_PAGE", classes = "back") {
        +TITLE
    }
    h1 {
        code {
            +page.nameOf(coverage.declaration)
        }
    }
    p("quiet") {
        +instanceWords(instances)
    }
    if (instances.covered + instances.unknown > 0) {
        if (page.merged.suites.size > 1) {
            for ((suite, ofSuite) in page.merged.suites.zip(coverage.instancesInSuites)) {
                p("quiet") {
                    +"$suite: ${instanceWords(ofSuite).lowercase()}"
                }
            }
        }
        if (coverage.featureContents.isNotEmpty()) {
            h2 {
                +"Uncovered Features"
            }
            uncoveredFeatures(page, coverage.featureContents)
        }
        if (coverage.featurePairs.isNotEmpty()) {
            featurePairs(page, coverage)
        }
    }
    h2 {
        +"Source"
    }
    source(page, coverage.declaration)
}

private fun instanceWords(instances: Count): String {
    val undecided = if (instances.unknown > 0) {
        ", ${instances.unknown} $UNDECIDED"
    } else {
        ""
    }
    if (instances.covered == 0) {
        return "No instances$undecided"
    }
    return "Instances in ${instances.covered} of ${counted(instances.total, "case")}$undecided"
}

private fun <T> isCoveredBySome(uncovered: Uncovered<T>): Boolean {
    return uncovered.state == CoverageState.Covered
}

private fun FlowContent.uncoveredFeatures(page: Page, contents: List<Uncovered<LibraryElement>>) {
    val alike = contents.sortedBy(::isCoveredBySome).groupBy {
        it.subject.family to page.remarkOf(it)
    }
    ul("uncovered") {
        for ((key, ofFamily) in alike) {
            li {
                marked(
                    page.words.markdownOf(
                        ofFamily.map {
                            it.subject
                        },
                    ),
                )
                remark(key.second)
            }
        }
    }
}

private fun FlowContent.featurePairs(page: Page, coverage: ClassCoverage) {
    details {
        summary {
            h2 {
                +"Uncovered Feature Pairs"
            }
            span("total") {
                counts(
                    coverage.featurePairs.map {
                        it.stateInSuites.first { state ->
                            state != CoverageState.Covered
                        }
                    },
                )
            }
        }
        pairs(page, coverage.featurePairs)
        if (coverage.improbablePairs.isNotEmpty()) {
            h3 {
                +"Probably Impossible"
            }
            pairs(page, coverage.improbablePairs)
        }
    }
}

private fun FlowContent.pairs(page: Page, pairs: List<Uncovered<PairedContents>>) {
    ul("uncovered") {
        for ((remark, alike) in pairs.sortedBy(::isCoveredBySome).groupBy(page::remarkOf)) {
            val groups = groupsOf(
                alike.map {
                    it.subject
                },
            )
            for (group in groups) {
                li {
                    marked(page.words.markdownOf(group.first))
                    span("quiet") {
                        +", and "
                    }
                    marked(page.words.markdownOf(group.second))
                    remark(remark)
                }
            }
        }
    }
}

private fun FlowOrPhrasingContent.remark(words: String?) {
    if (words != null) {
        val style = if (words == UNDECIDED) {
            "quiet note"
        } else {
            "note"
        }
        span(style) {
            marked(words)
        }
    }
}

private fun FlowContent.source(page: Page, declaration: LibraryElement) {
    val numbers = declaration.firstLine..declaration.lastLine
    val lines = numbers.map {
        page.source.lineOrNull(declaration.file, it)
    }
    p("legend") {
        for (state in CoverageState.entries) {
            if (state != CoverageState.Undecided || lines.any { it?.state?.coverage == state }) {
                span(state.name.lowercase()) {
                    +state.name.lowercase()
                }
            }
        }
        if (lines.any { it?.hasUnnoticedMutant == true }) {
            span("mutant") {
                +"unnoticed mutant"
            }
        }
    }
    val text = page.sources.getValue(declaration.file).subList(numbers.first - 1, numbers.last)
    div("source") {
        for ((index, tokens) in tokenLinesOf(text).withIndex()) {
            val line = lines[index]
            div("line ${lineStyle(line)}") {
                span("gutter") {
                    +"${numbers.first + index}"
                }
                code {
                    for (token in tokens) {
                        if (token.style == null) {
                            +token.text
                        } else {
                            span(token.style) {
                                +token.text
                            }
                        }
                    }
                }
                remark(line?.note)
            }
        }
    }
}

private fun lineStyle(line: LineCoverage?): String {
    val coverage = line?.state?.coverage
    return if (line?.hasUnnoticedMutant == true && coverage != CoverageState.Uncovered) {
        "mutant"
    } else {
        coverage?.name?.lowercase().orEmpty()
    }
}

private fun counted(count: Int, noun: String): String {
    return if (count == 1) {
        "1 $noun"
    } else {
        "$count ${noun}s"
    }
}

private fun FlowOrPhrasingContent.marked(markdown: String) {
    markdown.split('`').forEachIndexed { index, part ->
        if (index % 2 == 1) {
            code {
                +part
            }
        } else {
            +part
        }
    }
}
