---
title: Testing a Semantic Library
description: Test the rules of a semantic library one at a time with mocks, record what the tests reach of the library, and read the coverage report.
---

# Testing a Semantic Library

Every verdict about a model rests on the semantic library the model is written on. A library is tested as a model is verified: a test is a [verification case](../lessons/modeling-and-verification.md) whose expected verdict is known. Coverage then shows which parts of the library no test reaches.

## A test for one rule

Take a small library in which a transition moves from one state to another when its accept action is triggered and its guard is open:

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

abstract class AcceptAction {
    prop isTriggered(): bool {
        return true
    }
}

abstract class Guard {
    prop isOpen(): bool {
        return true
    }
}

class Transition {
    refers from: State
    refers to: State
    contains acceptAction: AcceptAction
    contains guard: Guard

    redefine tran {
        assume(from.isActive() && acceptAction.isTriggered() && guard.isOpen())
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

The first page, *Library Coverage*, lists the classes of the library. The table of *Uncovered Classes* counts for each class what no case covers: operations, branches, features, and feature pairs. *Classes Without Instances* are those no case has an instance of. With several suites, each has columns of its own. A global feature belongs to no class, so an uncovered one is only in `result.json`.

The page of a class names what is counted there and shows the source of the class. The class `Transition` above shows what is counted:

- An operation is covered when it runs in some reachable state of some case. The page marks each line as covered or uncovered and says why an uncovered one is: it is never called, no case inlines it, or it never runs.
- A branch is one way an operation can go: an `if` whose condition is true or false, one alternative of a `choice`, or an inline `for` over no, one, or several elements. The source says on the line of the operation which of them no case takes, such as "never false". The branches of an uncovered operation are not counted.
- Feature coverage tells what a feature of an instance holds: an instance of some class, nothing, one, or several, or whether the feature is redefined. Both cases above redefine the `guard` and leave the `acceptAction` as it is. The report therefore lists two uncovered features: "`acceptAction` is redefined" and "`guard` is not redefined". Two more things are told about an instance: how many others refer to it, and which feature holds it.
- Pairwise feature coverage tells which two of these occur in one instance. When one test redefines the `guard` and another the `acceptAction`, both features are covered. The feature pair "`acceptAction` is redefined, and `guard` is redefined" stays uncovered until one transition redefines both. A feature pair counts only once each of its two parts is covered, so a new test can add uncovered feature pairs.

Some feature pairs cannot occur in any model. The report cannot tell which. The ones under *Probably Impossible* are those whose two parts both occur in most cases and still never in one instance, and the table does not count them.

What the recording left open is undecided and counted apart: the time ran out, a backend failed, or a case was recorded up to an earlier time only.

A covered line is not a checked one: a case can run a rule whose result its property never observes.

## The files

`coverage.json` holds a format `version`, the `library`, and the `case`. The library lists its files with their hashes, a `fingerprint` over them, and its `elements`, each with an identifier, a kind, a name, and its lines, and a class also with its superclasses in the library. The case lists the identifiers it covers at each recorded time.

The report folder also holds `result.json`, for programs, with more than the page shows:

- `totals`, for the library, each suite, and each file: how many elements of each kind are covered at each of the three times.
- `gaps`: every element that is not fully covered, with its place and its state, `not-reachable`, `not-compiled`, `not-run`, or `undecided`.
- `cases` and `elementCases`: the cases, and for each covered element the positions in `cases` of those that cover it, at the last time it is covered.
- `uncoveredFeaturePairs`, each with its kind: `present` when both features hold something, `empty` when one of them holds nothing or is not redefined, and `common` when both parts occur in most cases. `undecidedFeaturePairs` lists the undecided ones.
- `steps`, `uncoveredSteps`, and `undecidedSteps`, with `--coverage-steps`: which operations run in one step after another.
