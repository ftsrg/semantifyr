/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.BinaryTerm
import tools.refinery.logic.term.Term

class DataRowAppendTerm<T>(
    valueType: Class<T>,
    left: Term<DataRow>,
    right: Term<T>,
) : BinaryTerm<DataRow, DataRow, T>(DataRow::class.java, DataRow::class.java, valueType, left, right) {

    override fun doEvaluate(
        row: DataRow,
        value: T & Any,
    ): DataRow {
        return DataRow(row.values + value)
    }

    override fun constructWithSubTerms(
        newLeft: Term<DataRow>,
        newRight: Term<T>,
    ): Term<DataRow> {
        return DataRowAppendTerm(rightType, newLeft, newRight)
    }

}
