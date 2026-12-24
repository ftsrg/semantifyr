/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SourceToken(
    val text: String,
    val style: String?,
)

private val keyword by lazy {
    val patterns = Json.parseToJsonElement(resource("oxsts.tmLanguage.json")).jsonObject.getValue("patterns").jsonArray
    val rule = patterns.map {
        it.jsonObject
    }.first {
        it["name"]?.jsonPrimitive?.content == "keyword.control.oxsts"
    }
    Regex(rule.getValue("match").jsonPrimitive.content)
}

private val token = Regex("""(?<comment>//.*|/\*[\s\S]*?\*/)|(?<string>"[^"\n]*")|(?<word>[A-Za-z_]\w*)(?<call>(?=\())?|(?<number>\d+)|(?<operator>:=|\.\.|[-+*/%<>=!&|?]+)|\s+|.""")

private val typeName = Regex("[A-Z].*|bool|int|real")

fun tokenLinesOf(lines: List<String>): List<List<SourceToken>> {
    val tokens = mutableListOf(mutableListOf<SourceToken>())
    for (match in token.findAll(lines.joinToString("\n"))) {
        val word = match.groups["word"]?.value
        val style = when {
            word == null -> listOf("comment", "string", "number", "operator").firstOrNull {
                match.groups[it] != null
            }
            keyword.matches(word) -> "keyword"
            typeName.matches(word) -> "type"
            match.groups["call"] != null -> "function"
            else -> null
        }
        match.value.split("\n").forEachIndexed { index, text ->
            if (index > 0) {
                tokens += mutableListOf<SourceToken>()
            }
            tokens.last() += SourceToken(text, style)
        }
    }
    return tokens
}
