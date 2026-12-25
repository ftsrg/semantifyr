---
title: Testing a Semantic Library
description: Test the rules of a semantic library one at a time with mocks, choose the level of a test, record what the tests reach of the library, find the changes of the library they do not notice, and read the report.
---

# Testing a Semantic Library

Every verdict about a model rests on the semantic library the model is written on. A library is tested as a model is verified: a test is a [verification case](../lessons/modeling-and-verification.md) whose expected verdict is known. Coverage then shows which parts of the library no test reaches, and mutation testing shows which changes of it no test notices.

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

A test of the rule "a closed guard blocks the transition" needs two cases. The invariant states the rule. The reachability case shows that the transition can fire at all, because an invariant also passes when nothing ever happens. It has to reach the situation the invariant speaks about, and not just some state: beside "an inactive state runs no exit action" stands a case that leaves an inactive state, because the invariant also holds when leaving one is impossible.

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

Two choices keep mocks and cases short:

- Extend a concrete class of the library rather than an abstract one. A mock then redefines only what the construct calls. A mock of an abstract class has to give a body to every abstract operation, and most of these bodies stay empty.
- Run the construct in the `init` of the arrangement when one step is enough. Every state of the case is then a state after that step, so the invariant needs no variable that says whether the step has happened.

An order inside a step is not visible to a property, which reads only the states between steps. Let every mock take a number when it is called, and compare the numbers:

```oxsts continue
class Counter {
    var calls: int := 0

    tran add() {
        calls := calls + 1
    }
}

global containment counter: Counter

class NumberedState : State {
    var enteredAt: int := 0
    var leftAt: int := 0

    redefine prop isActive(): bool {
        return true
    }

    redefine tran enter() {
        inline counter.add()
        enteredAt := counter.calls
    }

    redefine tran leave() {
        inline counter.add()
        leftAt := counter.calls
    }
}

abstract class FiredTransition {
    contains source: NumberedState
    contains target: NumberedState
    contains transition: Transition {
        redefine refers from: State = source
        redefine refers to: State = target
        redefine contains guard: MockGuard
    }

    redefine init {
        inline transition.guard.init()
        inline transition.main()
    }
}

@VerificationCase
class SourceIsLeftBeforeTheTargetIsEntered : FiredTransition {
    redefine prop {
        return AG source.leftAt < target.enteredAt
    }
}

@VerificationCase
class SourceIsLeftAndTheTargetIsEntered : FiredTransition {
    redefine prop {
        return EF (source.leftAt > 0 && target.enteredAt > 0)
    }
}
```

A mock that blocks where the library would not leaves the case without any state, and then its invariant holds. The reachability case notices that too.

## Levels of tests

A rule belongs to the lowest level that can hold it, and is stated there once:

- A **unit test** runs one construct, and mocks its neighbors. A rule that one construct decides belongs here, even when its situation needs several neighbors. When the test fails, the fault is in that construct.
- An **integration test** runs the few constructs that decide a rule together, such as a transition between two states of one composite state, whose scope the source and the target find together. It is a small model of the modeling language wherever the language can express it.
- An **end-to-end test** is a complete model with its requirements. It shows that the constructs work together, and says little about which one is at fault when it fails.

The compile-time coverage of a unit test shows whether it is one: the operations it covers belong to one class and the classes it extends. An operation of another class is one that a mock forgot to redefine.

The SysML v2 library is tested this way. Its unit tests are in [`models/unit`](https://github.com/ftsrg/semantifyr/tree/main/subprojects/frontends/sysml/models/unit), a folder for each construct with its mocks beside the cases, and its integration tests are SysML v2 models in [`models/integration`](https://github.com/ftsrg/semantifyr/tree/main/subprojects/frontends/sysml/models/integration).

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
- Feature coverage tells what a feature of an instance holds: an instance of some class, nothing, one, or several, or whether the feature is redefined. `ClosedGuardBlocks` and `TransitionFires` redefine the `guard` and leave the `acceptAction` as it is. The report therefore lists two uncovered features: "`acceptAction` is redefined" and "`guard` is not redefined". Two more things are told about an instance: how many others refer to it, and which feature holds it.
- Pairwise feature coverage tells which two of these occur in one instance. When one test redefines the `guard` and another the `acceptAction`, both features are covered. The feature pair "`acceptAction` is redefined, and `guard` is redefined" stays uncovered until one transition redefines both. A feature pair counts only once each of its two parts is covered, so a new test can add uncovered feature pairs.

Some feature pairs cannot occur in any model. The report cannot tell which. The ones under *Probably Impossible* are those whose two parts both occur in most cases and still never in one instance, and the table does not count them.

What the recording left open is undecided and counted apart: the time ran out, a backend failed, or a case was recorded up to an earlier time only.

A covered line is not a checked one: a case can run a rule whose result its property never observes. Mutation testing finds those. The line of a [`@Trace`](../reference/library-and-output/standard-library.md#trace) property is covered wherever its class has an instance, because the trace reads it without a call, so it says nothing about the tests.

## Mutation testing

A mutant is the library with one small change. A case notices a mutant when its verdict is another one than with the library itself. A mutant that every case leaves unnoticed is a fault the tests would not find.

`mutate` takes the same model, libraries, and options as `verify`, makes the mutants, and asks each case about those it contains:

```bash
semantifyr mutate --library library --artifact-directory mutated/unit tests/unit
```

These changes are made to the operations and conditions of the library, never to a test or its mocks:

- An assignment, a `havoc`, or an inline call is removed.
- A condition that is evaluated at run time is always true, or always false. Each part of an `&&` or `||` is a condition of its own.
- A branch of a `choice` or of a transition is removed.
- An operator is replaced: `&&` and `||` by each other, `<` and `<=` by each other, `>` and `>=` by each other, `+` and `-` by each other, `*` by `+`, and `/` by `*`.
- With `--swaps`, two neighboring operations are swapped. Many of these mutants cannot be noticed, because the order makes no difference.

What the [compiler](../compilation/index.mdx) decides has no mutants: the condition of an `inline if`, the range of an `inline for`, and a condition that decides whether the property is an `AG` or an `EF`. The range of a `for` has none either, and neither has a [`@Trace`](../reference/library-and-output/standard-library.md#trace) property that nothing in the library calls, since no verdict depends on it.

A case is first verified with the library itself. If that gives no trusted verdict, the case is left out and says so. A case that fails can notice mutants as well as one that passes.

A mutant that blocks every step, or leaves no initial state, makes every invariant hold and no state reachable. An invariant that passes does not notice it, and its reachability case does.

A mutant leaves the run once a case has noticed it. `--keep-noticed` asks every case about all its mutants, which takes longer and shows which mutants only one case notices.

`semantifyr coverage` adds the mutants to the report. It takes the folders of both runs, and two folders of one name are the same suite when one holds the coverage and the other the mutants:

```bash
semantifyr coverage recorded/unit mutated/unit --library library --output coverage-report
```

The first page then tells two figures. Mutation coverage is the share of all mutants that some case notices. Test strength is the share among the mutants that some case contains. A low mutation coverage with a high test strength asks for cases that reach more of the library. A low test strength asks for cases that observe more of what they already run.

The table counts the *Unnoticed Mutants* of each class: those that some case contains and none notices. The page of the class marks their lines and names the changes. For `ClosedGuardBlocks` and `TransitionFires` alone, the class `Transition` has two such lines:

- The `assume` is "unnoticed if `&&` is `||`, `from.isActive()` is true, or `acceptAction.isTriggered()` is true". `MockState` is always active, so no case shows that a transition needs an active source.
- `inline from.leave()` is "unnoticed if removed". `MockState` does nothing in `leave`, so no case shows that the source is left.

A `var` in the mock for each of the two, as `entered` does for `enter`, and a case that reads it close the gap. A mutant that no case contains is on an uncovered line and is not marked again. What time or a backend left open is undecided, and counts as neither noticed nor unnoticed.

## The files

`coverage.json` holds a format `version`, the `library`, and the `case`. The library lists its files with their hashes, a `fingerprint` over them, and its `elements`, each with an identifier, a kind, a name, and its lines, and a class also with its superclasses in the library. The case lists the identifiers it covers at each recorded time.

The report folder also holds `result.json`, for programs, with more than the page shows:

- `totals`, for the library, each suite, and each file: how many elements of each kind are covered at each of the three times.
- `gaps`: every element that is not fully covered, with its place and its state, `not-reachable`, `not-compiled`, `not-run`, or `undecided`.
- `cases` and `elementCases`: the cases, and for each covered element the positions in `cases` of those that cover it, at the last time it is covered.
- `uncoveredFeaturePairs`, each with its kind: `present` when both features hold something, `empty` when one of them holds nothing or is not redefined, and `common` when both parts occur in most cases. `undecidedFeaturePairs` lists the undecided ones.
- `steps`, `uncoveredSteps`, and `undecidedSteps`, with `--coverage-steps`: which operations run in one step after another.
- `mutation`, with the files of `mutate`: the `count` for the library and each suite, and each of the `mutants` with its `state`, `noticed`, `unnoticed`, `undecided`, or `not-contained`, the number of cases that contain it, and the positions in `mutation.cases` of those that notice it.

`mutate` writes a `mutation.json` for each case. It holds a format `version`, the `fingerprint` of the library, its `mutants`, and the `case`. A mutant has an identifier, a kind, the identifier of the operation or property it changes, the changed text, and its lines. The case lists the mutants it has `contained`, `noticed`, `unnoticed`, and `undecided`. A contained mutant in none of the last three had left the run.
