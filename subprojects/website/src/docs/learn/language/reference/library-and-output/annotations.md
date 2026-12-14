---
title: Annotations
slug: /learn/language/reference/annotations
sidebar_position: 2
description: The annotations of the Semantifyr Language, how to apply them, pass their arguments, and declare your own.
---

# Annotations

An annotation attaches metadata to a declaration. The toolchain reads the standard annotations, such as `@VerificationCase`, and does not interpret the ones you declare yourself.

## Applying an Annotation

Write `@` and the annotation's name before a declaration:

```oxsts
@VerificationCase
class StaysBelow100 {
  @Control
  var value: int := 0

  redefine prop {
    return AG value < 100
  }
}
```

## Arguments

Pass arguments in parentheses, by position or by name, as in a [property call](../classes-and-behaviour/properties.md#calling-a-property). This case has a summary and a tag:

```oxsts
@VerificationCase("Never negative")
@Tag(category = "slow")
class NeverNegative {
  var value: int := 0

  redefine prop {
    return AG value >= 0
  }
}
```

As in a call, every required parameter takes an argument, and an argument beyond the parameters is an error. Arguments must be constants, because an annotation has no instance: an argument that reads a variable or a feature is an error.

## Standard Annotations

The [standard library](standard-library.md#annotations) declares the standard annotations and describes what each one does. Each names the kinds of declaration it applies to with [`@Target`](standard-library.md#target), and using it on another is an error:

```oxsts issue=OXSTS.INCORRECT_ANNOTATION_TARGET
@Trace // an error
class Lamp {
}
```

An annotation belongs to the declaration it is written on. A subclass of a verification case is a case only if it is marked too, and a redefinition does not keep the annotations of the member it redefines. `@Trace` is the exception: a redefinition of a traced transition or property is traced as well.

## Declaring an Annotation

Declare an annotation with `annotation`, a name, and its parameters, if it has any:

```oxsts
annotation Important

annotation Description(text: string)
```

Parameters are declared as for a [property](../classes-and-behaviour/properties.md#parameters). This transition carries a description:

```oxsts continue
class Counter {
  var value: int := 0

  @Description("Increments the value by one")
  tran increment() {
    value := value + 1
  }
}
```

An annotation you declare may go on any declaration. Write `@Target` on it, once for each [`DeclarationKind`](standard-library.md#declarationkind) it allows, to allow only those kinds; on another kind it is then an error:

```oxsts issue=OXSTS.INCORRECT_ANNOTATION_TARGET
@Target(DeclarationKind::Transition)
annotation Step

@Step // an error
class Machine {
}
```

## Annotations in the Trace

A [traced](standard-library.md#trace) transition or property carries the annotations you declare on it, and those on the declarations it redefines, into the trace of a verification result, with their arguments. A library uses them to tell the trace's reader what a call or a value means:

```oxsts
annotation Role(name: string)

class Lamp {
  var level: int := 0

  @Trace
  @Role("lit")
  prop lit(): bool {
    return level > 0
  }
}
```
