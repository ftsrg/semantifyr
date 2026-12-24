/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.Term
import tools.refinery.logic.term.UnaryTerm

class DataRowStartTerm<T>(
    valueType: Class<T>,
    body: Term<T>,
) : UnaryTerm<DataRow, T>(DataRow::class.java, valueType, body) {

    override fun doEvaluate(value: T & Any): DataRow {
        return DataRow(listOf(value))
    }

    override fun constructWithBody(newBody: Term<T>): Term<DataRow> {
        return DataRowStartTerm(bodyType, newBody)
    }

}
