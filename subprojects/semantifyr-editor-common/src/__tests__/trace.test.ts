/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it } from "vitest";
import { formatReportValue, lastNameSegment, shortenPath, traceCalls, traceStates } from "../trace.ts";
import type { ReportCall, ReportTrace } from "../wire.ts";

function call(self: string, transition: string, calls: ReportCall[] = []): ReportCall {
    return { self, transition, arguments: {}, calls };
}

function trace(overrides: Partial<ReportTrace>): ReportTrace {
    return {
        variables: [],
        initial: { state: 0, calls: [] },
        states: [{ values: {}, properties: [] }],
        steps: [],
        constants: [],
        absent: [],
        ...overrides,
    };
}

describe("traceStates", () => {
    const lamp = trace({
        states: [
            { values: { "root.lamp.on": false, "root.lamp.level": 0 }, properties: [] },
            { values: { "root.lamp.on": true, "root.lamp.level": 0 }, properties: [] },
            { values: { "root.lamp.on": true }, properties: [] },
        ],
        steps: [
            { source: 0, target: 1, elapsed: 0, calls: [] },
            { source: 1, target: 2, elapsed: 0, calls: [] },
            { source: 2, target: 0, elapsed: 0, calls: [] },
        ],
    });

    it("starts at the initial state and gives each step the values its target holds, those its source held otherwise marked as changes", () => {
        const states = traceStates(lamp);

        expect(states.start).toEqual([{ variable: "root.lamp.on", value: "false" }, { variable: "root.lamp.level", value: "0" }]);
        expect(states.steps[0]?.variables).toEqual([
            { variable: "root.lamp.on", value: "true", previous: "false", changed: true },
            { variable: "root.lamp.level", value: "0", previous: "0", changed: false },
        ]);
    });

    it("claims nothing for a value the target state does not hold", () => {
        expect(traceStates(lamp).steps[1]?.variables).toEqual([{ variable: "root.lamp.on", value: "true", previous: "true", changed: false }]);
    });

    it("lists observed properties as calls beside the variables, constants once at the start, and those without a value apart", () => {
        const lit = (value: boolean) => {
            return [{ self: "root.lamp", property: "example::Lamp::lit", value }];
        };
        const states = traceStates(trace({
            states: [
                { values: { "root.lamp.level": 0 }, properties: lit(false) },
                { values: { "root.lamp.level": 0 }, properties: lit(true) },
            ],
            steps: [{ source: 0, target: 1, elapsed: 0, calls: [] }],
            constants: [{ self: "root.lamp", property: "example::Lamp::wattage", value: 60 }],
            absent: [{ self: "root.lamp", property: "example::Lamp::heat" }],
        }));

        expect(states.start).toEqual([
            { variable: "root.lamp.level", value: "0" },
            { variable: "root.lamp.lit()", value: "false" },
            { variable: "root.lamp.wattage()", value: "60" },
        ]);
        expect(states.steps[0]?.variables).toEqual([
            { variable: "root.lamp.level", value: "0", previous: "0", changed: false },
            { variable: "root.lamp.lit()", value: "true", previous: "false", changed: true },
        ]);
        expect(states.absent).toEqual(["root.lamp.heat()"]);
    });

    it("compares a step back to an earlier state with its own source, claiming no change for a value the source does not hold", () => {
        expect(traceStates(lamp).steps[2]?.variables).toEqual([
            { variable: "root.lamp.on", value: "false", previous: "true", changed: true },
            { variable: "root.lamp.level", value: "0", previous: undefined, changed: false },
        ]);
    });

});

describe("elapsed time of a step", () => {
    const step = { source: 0, target: 1, calls: [call("root.lamp", "Lamp::toggle")] };

    function elapsed(timed: Partial<ReportTrace>): (string | null)[] {
        const timedTrace = trace({ states: [{ values: {}, properties: [] }, { values: {}, properties: [] }], ...timed });
        const [state] = traceStates(timedTrace).steps;
        const [calls] = traceCalls(timedTrace).steps;
        if (state === undefined || calls === undefined) {
            throw new Error("the trace has no step");
        }
        return [state.elapsed, calls.elapsed];
    }

    it("is given in a model that keeps a clock or lets time pass, and not in one that does neither", () => {
        const clock = [{ variable: "root.timer", type: { kind: "datatype" as const, name: "semantifyr::clock" }, slot: null }];

        expect(elapsed({ steps: [{ ...step, elapsed: "3/2" }] })).toEqual(["3/2", "3/2"]);
        expect(elapsed({ variables: clock, steps: [{ ...step, elapsed: 0 }] })).toEqual(["0", "0"]);
        expect(elapsed({ steps: [{ ...step, elapsed: 0 }] })).toEqual([null, null]);
    });

    it("is not given for the step init makes", () => {
        expect(traceCalls(trace({ states: [{ values: {}, properties: [] }, { values: {}, properties: [] }], steps: [{ ...step, elapsed: "3/2" }] })).initialized.elapsed).toBeNull();
    });
});

describe("formatReportValue", () => {
    it("writes every JSON value of a report", () => {
        expect([true, 3, "Red", null, "9007199254740993", [1, 2], { x: 1, inner: { on: false } }].map((value) => {
            return formatReportValue(value);
        })).toEqual(["true", "3", "Red", "null", "9007199254740993", "[1, 2]", "{x: 1, inner: {on: false}}"]);
    });
});

describe("traceCalls", () => {
    const calls = trace({
        states: [{ values: {}, properties: [] }, { values: {}, properties: [] }, { values: {}, properties: [] }],
        steps: [
            {
                source: 0,
                target: 1,
                elapsed: 0,
                calls: [
                    { self: "root.track.transition", transition: "Transition::fire", arguments: { item: { speed: 2 } }, calls: [call("root.track.port", "Port::send")] },
                ],
            },
            { source: 1, target: 2, elapsed: 0, calls: [] },
        ],
    });

    it("starts every step with the environment's call on the root instance, init first and main after it, which encloses the recorded calls", () => {
        const result = traceCalls(calls);

        expect(result.initialized.calls.map((entry) => {
            return [entry.self, entry.transition, entry.enclosing, entry.depth];
        })).toEqual([
            ["root", "init", null, 0],
        ]);
        expect(result.steps.map((step) => {
            return step.calls.map((entry) => {
                return [entry.self, entry.transition, entry.enclosing, entry.depth];
            });
        })).toEqual([
            [
                ["root", "main", null, 0],
                ["root.track.transition", "Transition::fire", 0, 1],
                ["root.track.port", "Port::send", 1, 2],
            ],
            [
                ["root", "main", null, 0],
            ],
        ]);
    });

    it("gives a call its argument values", () => {
        expect(traceCalls(calls).steps[0]?.calls[1]?.arguments).toEqual([{ parameter: "item", value: "{speed: 2}" }]);
    });

    it("has a lifeline for the root instance, then one per instance in the order of its first call", () => {
        expect(traceCalls(calls).lifelines).toEqual(["root", "root.track.transition", "root.track.port"]);
    });

    it("has no lifeline and no step when no call was recorded", () => {
        const result = traceCalls(trace({ states: [{ values: {}, properties: [] }, { values: {}, properties: [] }], steps: [{ source: 0, target: 1, elapsed: 0, calls: [] }] }));

        expect(result.lifelines).toEqual([]);
        expect(result.steps).toEqual([]);
    });
});

describe("shortenPath", () => {
    it("keeps the last segments that fit and marks the cut", () => {
        expect(shortenPath("root.system.trackA.Behaviour.activeState", 30)).toBe("…trackA.Behaviour.activeState");
        expect(shortenPath("root.system", 30)).toBe("root.system");
    });

    it("keeps the last segment however long it is", () => {
        expect(shortenPath("root.UnnamedTransitionUsage12", 10)).toBe("…UnnamedTransitionUsage12");
    });
});

describe("lastNameSegment", () => {
    it("names a qualified name by its last segment", () => {
        expect(lastNameSegment("semantifyr::sysml::states::Transition::fire")).toBe("fire");
        expect(lastNameSegment("fire")).toBe("fire");
    });
});
