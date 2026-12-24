---
title: Properties
slug: /learn/language/reference/properties
sidebar_position: 7
description: The properties of the Semantifyr Language, values computed from the state, with parameters, calls, and the verification property.
---

import Planned from '@site/src/components/Planned';

# Properties

A property computes a value from the state, without changing it. Use properties in conditions and as the verification property.

## Declaring a Property

Declare a property with `prop`, a name, parameters, a return type, and a body with one `return`:

```oxsts
class Counter {
  var value: int := 0

  prop isPositive(): bool {
    return value > 0
  }
}
```

A property can be `abstract`, and a subclass can [redefine](classes.md#redefining-members) it.

## Parameters

Write parameters in parentheses, each with a name and a type:

```oxsts
class Counter {
  var value: int := 0

  prop isAtLeast(threshold: int): bool {
    return value >= threshold
  }
}
```

A parameter of multiplicity `[0..1]` is optional. A call can leave it out, and it is then `nothing`. Optional parameters come after the required ones.

A parameter can also hold an instance, and the body can read its members:

```oxsts
// hide-start
class Worker {
  var done: bool := false
}

// hide-end
class Supervisor {
  prop isDone(worker: Worker): bool {
    return worker.done
  }
}
```

Writing a member through such a parameter, or reading one with `?.`, needs a [`static`](#static-parameters) parameter.

### Static Parameters

A parameter is read as the model runs, like a variable. Mark a parameter `static` to evaluate it at [compile time](../index.md#compile-time-and-run-time), so the body can use it where the compiler evaluates an expression, as in the condition of an [`inline if`](inline-operations.md#inline-if):

```oxsts
class Gauge {
  var value: int := 0

  tran raise(static step: int) {
    inline if (step > 0) {
      value := value + step
    }
  }
}
```

An argument of a static parameter must be known at compile time: one that reads a variable or a parameter that is not static is an error.

## Calling a Property

Call a property by its name, as in `exceeds(10)`, or on another instance, as in `a.atLimit()`:

```oxsts
class Counter {
  var value: int := 0

  prop exceeds(limit: int): bool {
    return value > limit
  }

  prop atLimit(): bool {
    return exceeds(10)
  }
}

class Pair {
  contains a: Counter
  contains b: Counter

  prop bothAtLimit(): bool {
    return a.atLimit() && b.atLimit()
  }
}
```

A property is read only by a call: naming it without parentheses, as in `atLimit`, is an error.

You can name arguments, as in `exceeds(limit = 10)`. Named arguments come after the positional ones. Every required parameter needs an argument. A parameter takes at most one argument, by position or by name. Each argument must be assignable to its parameter ([Assignability](../foundations/types.md#assignability)).

To read a member of a call's result, put the call in parentheses, as in `(first()).value`. Without the parentheses, `first().value` is a syntax error.

## Observing a Property

Mark a named property without parameters with [`@Trace`](../library-and-output/standard-library.md#trace) to see its value in the trace of a verification: the trace lists it for every instance of its class in every state, or once if the compiler knows the value.

```oxsts
class Lamp {
  var level: int := 0

  @Trace
  prop lit(): bool {
    return level > 0
  }
}
```

An observed property returns one value that is not a record, reads no clock, and is not temporal. An instance on which it may have no value is an error that names the instance: the property reads through a reference that may hold nothing, divides by a value that may be zero, or indexes an array by a run-time index.

Observing a property does not change the verdict. A value the [backend](../../../backends/index.mdx#observed-values) cannot hold is marked absent in the trace.

## The Verification Property

A verification case checks its unnamed property, `prop`. Give a case its own with `redefine prop`:

```oxsts
// hide-start
class Counter {
  var value: int := 0
}

// hide-end
@VerificationCase
class StaysBelow100 {
  contains counter: Counter

  redefine prop {
    return AG counter.value < 100
  }
}
```

The verification property returns `AG e` or `EF e`. `AG e` holds if `e` holds in every reachable state. `EF e` holds if `e` holds in at least one reachable state. `AG` and `EF` can only stand at the start of the expression a property returns, so they cannot be nested or negated.

The verdict is Passed if the property holds, and Failed if it does not ([verdicts](../../../backends/portfolios-and-verdicts.mdx#the-verdict-from-the-answers)).

<Planned>

CTL* properties are planned. Today only `AG` and `EF` are supported.

</Planned>
