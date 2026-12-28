---
title: Patterns
slug: /learn/language/reference/patterns
sidebar_position: 9
description: The patterns of the Semantifyr Language, predicates over the instances of a model, with error and warning predicates, class invariants, features derived by a pattern, and pattern calls.
---

# Patterns

A pattern is a predicate over the instances of a model and their compile-time values. The compiler evaluates the patterns once, right after it creates the instances ([Instantiation](../../compilation/index.mdx#instantiation)), so a pattern reads features and their bindings, never variables.

## Predicates

`pred` declares a pattern in a package. Its parameters are written `name: Type`, typed by a class or by `int`, `real`, `bool`, `string`, or an enumeration. Its body is a block of literals, one a line:

```oxsts
class State

class Transition {
  refers source: State
  refers target: State
}

pred step(origin: State, destination: State) {
  Transition(transition)
  source(transition, origin)
  target(transition, destination)
}
```

A block of one or more literals holds when all of them hold, and a body of several blocks joined by `or`, as the branches of a transition, holds when one of them does. A literal may end with `;`. A `+` or `-` after a term continues it, so a literal does not start with a sign, and a literal starting with `(` after a line ending in a name reads as a call of that name unless a `;` ends the line. A literal either compares two values or calls a class, a feature, or another pattern. `Transition(transition)` holds for the instances of `Transition`, and `source(transition, origin)` where `origin` is the source of `transition`. A variable that is not a parameter, as `transition`, stands for any instance that makes the block hold, and `_` for one used nowhere else, as an argument of a call or an instance compared with `==` or `!=`, never in a term.

A call negated with `!` holds where the call does not, and a variable of a negated call is either bound elsewhere or used only there. A name used only inside negated calls, aggregations, or `== nothing` tests is a separate variable in each. A pattern calls itself only through the transitive closure of a relation of two instances, written `+` between the name and its arguments: `next+(origin, destination)` is a closure, `size + (limit)` an addition.

```oxsts
class State {
  refers next: State[0..*]
}

pred reaches(origin: State, destination: State) {
  next+(origin, destination)
}

pred unreachable(origin: State, destination: State) {
  State(origin)
  State(destination)
  !next+(origin, destination)
}

pred adjacent(first: State, second: State) {
  next(first, second)
} or {
  next(second, first)
}
```

The standard library's [`uncontained` and `siblings`](../library-and-output/standard-library.md#patterns) read the containment tree through the [`parent` of `Anything`](features.md#container), and `Anything::children+(ancestor, descendant)` relates an instance to every instance it contains, directly or through others.

A pattern names a class, a feature, or a pattern as an expression does, through its package and its imports. A feature is named by its simple name when nothing else the pattern sees has that name: no class, pattern, global feature, or feature of another class. Otherwise it is named through its class, as `Class::feature`, or by its qualified name, and a feature declared in the block of another through that feature, as `Lamp::light::bulb`. In a class, its own features come first. A global feature is called with its instance alone, as `globalEvent(event)`, and a global data feature without a holder, as the term `limit()` or the relation `limit(value)`; a variable named as a global is a new variable, and a warning says so.

## Values

A data feature is called as a term, `capacity(queue)`, or as a relation, `capacity(queue, size)`, where the variable `size` takes its value and its type. A comparison binds no variable. Values are compared with `==`, `!=`, `<`, `<=`, `>`, and `>=`, computed with `+`, `-`, `*`, and `/`, and written as the literals of the language: `1`, `1.5`, `2e3`, `true`, `"text"`, or `Color::Red`. A pattern has data parameters too:

```oxsts
class Message

class Queue {
  refers capacity: int = 2
  contains messages: Message[0..*]
}

pred small(queue: Queue, size: int) {
  capacity(queue, size)
  size < 2
}

pred crowded(queue: Queue) {
  count { messages(queue, _) } > capacity(queue)
}
```

A data parameter that a block leaves unbound is an input: every call gives it a bound value, and an error or a warning predicate has none. `above` takes its `limit` from its callers:

```oxsts
class Queue {
  refers capacity: int = 2
  refers bound: int = 3
}

pred above(queue: Queue, limit: int) {
  capacity(queue) > limit
}

pred overBound(queue: Queue) {
  bound(queue, limit)
  above(queue, limit)
}
```

`count { call }` counts the matches of a call, which calls no pattern with inputs. `sum`, `min`, and `max` aggregate the value after `->`, as in `max { messages(queue, message) -> priority(message) }`. A division by zero has no value, so its literal does not match, as a term over an absent value does not.

A feature that is unbound or bound to `nothing` has no value, and a term over it does not match. Absence is tested as `capacity(queue) == nothing` or `!capacity(queue, _)`, presence as `capacity(queue) != nothing` or `capacity(queue, _)`. A binding a pattern reads that cannot be evaluated is a compile error. A `bool` feature called with its holder alone holds where it is `true`. An `any`-typed feature is compared by the kind of value it holds, an `int` taken as a `real` where a `real` is compared: `content(cell) != 3` holds where `content` holds a value of another kind, and `content(cell) == 3` does not. Its negated call with a value variable used nowhere else, `!content(cell, value)`, reads as `!content(cell, _)`. A block is refused when no choice of kinds for its `any`-typed values types all of its literals.

## Error Predicates

`error pred` declares a pattern that refuses every model it matches in. A string after its parameters is the message its matches are reported with:

```oxsts
class Port {
  refers capacity: int = 1
}

error pred negativeCapacity(port: Port) "The capacity of this port is negative" {
  capacity(port) < 0
}
```

A compilation evaluates the error predicates of its case's package, of the packages it imports, transitively, and of the packages declaring the class of an instance. Each match is a compile error with the message, followed by the arguments of the match, as in `The capacity of this port is negative (root.system.input)`. Without a message it names the predicate. The error is located on the nearest declaration of the case's package above the match's first instance argument, or on the case's class when it has none. An editor checks the patterns themselves, and reports a match after a compile or verify command.

## Warning Predicates

`warning pred` declares a pattern whose matches are warnings. It is written, evaluated, and located as an error predicate is, and the model still compiles and keeps its verdict:

```oxsts
class Port {
  refers capacity: int = 1
}

warning pred closedPort(port: Port) "This port holds no message" {
  capacity(port) == 0
}
```

A model that an error predicate refuses reports its errors only.

## Class Invariants

An `error pred` or a `warning pred` declared in a class is an invariant of its instances. `self` is the instance, and the features of the class are in scope:

```oxsts
class Message

class Queue {
  refers capacity: int = 1
  contains messages: Message[0..*]

  error pred overfull() "This queue holds more messages than its capacity" {
    count { messages(self, _) } > capacity(self)
  }
}
```

## Derived Features

A `derived refers` takes one pattern block in place of an `opposite`, never both, and no `or`: alternatives go into a named pattern the block calls. In the block, `self` is the holder and the feature's name is the value. The feature holds the instances its pattern matches, which its multiplicity bounds:

```oxsts
class Message {
  refers priority: int = 0
  var handled: bool := false
}

class Queue {
  contains messages: Message[0..*]

  derived refers urgent: Message[0..*] {
    messages(self, urgent)
    priority(urgent) > 1
  }

  redefine tran {
    inline for (message in urgent) {
      message.handled := true
    }
  }
}
```

The feature reads like any other in a compile-time expression, and `inline for` iterates its instances in the order of the instance tree. Its instances exist only once the patterns are evaluated, after instantiation, so no `subsets` and no multiplicity of a `contains` reads it; a variable's size may. Nor does a binding a pattern reads, directly or through the features it reads, where a feature reads the bindings of the features that redefine or subset it and of its opposite.

## Pattern Calls

A pattern called with every argument is a compile-time `bool`, and each argument is evaluable at compile time. A call gives the inputs too, as in `above(self, 5)`:

```oxsts
class Message {
  refers priority: int = 0
  var handled: bool := false
}

pred pressing(message: Message) {
  priority(message) > 1
}

class Handler {
  contains message: Message

  redefine tran {
    inline if (pressing(message)) {
      message.handled := true
    }
  }
}
```
