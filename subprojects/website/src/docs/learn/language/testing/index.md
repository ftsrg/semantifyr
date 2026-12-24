---
title: Testing a Semantic Library
description: Test the rules of a semantic library one at a time with mocks, record what the tests reach of the library, and read the coverage report.
---

# Testing a Semantic Library

Every verdict about a model rests on the semantic library the model is written on. A library is tested as a model is verified: a test is a [verification case](../lessons/modeling-and-verification.md) whose expected verdict is known. Coverage then shows which parts of the library no test reaches.

## A test for one rule

Take a small library in which a transition moves from one state to another when its guard is open:

```oxsts
package transitions

class State {
    var active: bool := false

    prop isActive(): bool {
        return active
    }

    tran enter() {
        active := true
    }

    tran leave() {
        active := false
    }
}

class Guard {
    prop isOpen(): bool {
        return true
    }
}

class Transition {
    refers from: State
    refers to: State
    contains guard: Guard

    redefine tran {
        assume(from.isActive() && guard.isOpen())
        inline from.leave()
        inline to.enter()
    }
}
```

A test of the rule "a closed guard blocks the transition" needs two cases. The invariant states the rule. The reachability case shows that the transition can fire at all, because an invariant also passes when nothing ever happens.

## Mocks

A test of a whole model runs many rules at once, and when it fails, any of them can be at fault. A mock stands in for a neighbor of the construct under test, so that only the construct's own rules run. It is a class that extends the neighbor's class and redefines every operation the construct calls:

```oxsts continue
class MockState : State {
    var entered: bool := false

    redefine prop isActive(): bool {
        return true
    }

    redefine tran enter() {
        entered := true
    }

    redefine tran leave() {
    }
}

class MockGuard : Guard {
    var open: bool := false

    redefine init {
        havoc(open)
    }

    redefine prop isOpen(): bool {
        return open
    }
}

class GuardedTransition {
    contains source: MockState
    contains target: MockState
    contains transition: Transition {
        redefine refers from: State = source
        redefine refers to: State = target
        redefine contains guard: MockGuard
    }

    redefine init {
        inline transition.guard.init()
    }

    redefine tran {
        inline transition.main()
    }
}

@VerificationCase
class ClosedGuardBlocks : GuardedTransition {
    redefine prop {
        return AG (!target.entered || transition.guard.open)
    }
}

@VerificationCase
class TransitionFires : GuardedTransition {
    redefine prop {
        return EF target.entered
    }
}
```

A mock answers with a `havoc` value where the rule must hold for every answer, and records in a variable what the construct did to it. An operation the mock does not redefine runs the library's code, and the coverage of the test shows it.

## Recording coverage

`--coverage` records what each case reaches of the library, at one of three times. Each time includes the ones before it, and what a later time counts is contained in what an earlier one counts:

- `static`: what the test uses, and what the calls lead to from there.
- `compile-time`: what the [compiler](../compilation/index.mdx) puts into the model of the case.
- `verification-time`: what runs in some reachable state.

```bash
semantifyr verify --library library --coverage verification-time --artifact-directory recorded/unit tests/unit
```

The same option of `semantifyr-sysml` and `semantifyr-gamma` records what the cases of a SysML v2 or Gamma model reach of the frontend's library. Each case gets a `coverage.json` beside its [report](../../backends/artifacts.mdx). Only the library is counted, never the test or its mocks.

## The report

`semantifyr coverage` merges the files of any number of runs into one report:

```bash
semantifyr coverage recorded/unit recorded/corpus --library library --output coverage-report
```

Each folder is a suite, named after the folder, and the report compares the suites. Two folders of one name are refused, and so is a file given twice. `--library` is the folder of the library the cases were recorded with. Files recorded with another version of the library are refused, because their lines would not match. The libraries of the frontends are in the folders `semantifyr-sysml` and `semantifyr-gamma` [unpack](../../backends/artifacts.mdx#folders) them into.

`index.html` is the report to read. It is one file and needs no server.

- *Where the tests do not reach* lists the gaps. Dead code comes first: no call leads to it from anything a test uses.
- *Totals* counts the same elements at every time, by kind, by suite, and by file.
- *The library* is the source. The mark of a line tells how far the tests get: not reachable, reachable but never compiled, compiled but never run, or run. A declaration or a property does not run, so for it, compiled is as far as it goes. The number beside a line opens the cases that reach it.

The report also shows gaps between lines that are all covered:

- A branch never taken, below its statement: the way an `if`, a `choice`, or an inline operation never went.
- A feature content never seen, below the feature or class it belongs to: what a feature holds, how many instances refer to one instance through a reference, or which feature holds an instance, that no test has. Examples are a transition without a guard, a state that is the `to` of several transitions, and a part held by another part.
- A feature pair never seen: two feature contents that one instance can have, both of which occur in the tests, and never together, such as a redefined guard and a timed trigger. A feature pair counts only once each of its contents occurs somewhere, so a new test can add feature pairs to the total. Some feature pairs are impossible. The report cannot tell which, but lists apart those whose two contents both occur in most cases and still never together.

An element is undecided when the recording leaves open how far the tests get: the time ran out, a backend failed, or a case that covers it was recorded up to an earlier time only.

A covered line is not a checked one: a case can run a rule whose result its property never observes.

## The files

`coverage.json` holds a format `version`, the `library`, and the `case`. The library lists its files with their hashes, a `fingerprint` over them, and its `elements`, each with an identifier, a kind, a name, and its lines. The case lists the identifiers it covers at each recorded time.

The report folder also holds `result.json`, for programs: the totals, the suites, the files, every gap with its place and its state (`not-reachable`, `not-compiled`, `not-run`, or `undecided`), and every uncovered feature pair with its kind: `present` when both features hold something, `empty` when one of them holds nothing or is not redefined, and `common` when both occur in most cases.
