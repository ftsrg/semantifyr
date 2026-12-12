/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.StatefulAggregate
import tools.refinery.logic.term.StatefulAggregator

object DataRowSetAggregator : StatefulAggregator<DataRowSet, DataRow> {

    override fun getResultType(): Class<DataRowSet> {
        return DataRowSet::class.java
    }

    override fun getInputType(): Class<DataRow> {
        return DataRow::class.java
    }

    override fun createEmptyAggregate(): StatefulAggregate<DataRowSet, DataRow> {
        return DataRowSetAggregate(LinkedHashMap())
    }

    private class DataRowSetAggregate(
        private val counts: LinkedHashMap<DataRow, Int>,
    ) : StatefulAggregate<DataRowSet, DataRow> {

        override fun add(value: DataRow) {
            counts.merge(value, 1) { count, added ->
                count + added
            }
        }

        override fun remove(value: DataRow) {
            counts.computeIfPresent(value) { _, count ->
                (count - 1).takeIf {
                    it > 0
                }
            }
        }

        override fun getResult(): DataRowSet {
            // a copy: Refinery detects a change by comparing the previous result with this one
            return DataRowSet(LinkedHashSet(counts.keys))
        }

        override fun isEmpty(): Boolean {
            return counts.isEmpty()
        }

        override fun deepCopy(): StatefulAggregate<DataRowSet, DataRow> {
            return DataRowSetAggregate(LinkedHashMap(counts))
        }

    }

}
