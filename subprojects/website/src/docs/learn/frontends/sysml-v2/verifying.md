---
title: 'Verifying SysML v2 Models'
sidebar_position: 1
description: Verify a SysML v2 model in Live or on your machine, and write its verification cases.
---

import CodeBlock from '@theme/CodeBlock';
import { selectDeclarations } from '@site/src/components/LiveEmbed';
import room from '@sysml-examples/room.sysml';

# Verifying SysML v2 Models

## In Live

Open [Live](https://live.semantifyr.org), pick one of its SysML v2 examples in the toolbar or write your own model, and press **Verify all**.

## On Your Machine

```bash
semantifyr-sysml verify model.sysml
```

In VS Code, see [Try in VS Code](../../start/vscode.md). To install either, see [Install](../../start/install.md).

### A Model Over a Folder

A model spread over the files of a folder is verified from the file that holds its verification cases, with the folder as its workspace:

```bash
semantifyr-sysml verify --workspace model model/checks/CrossStreet.sysml
```

The model's names resolve in every `.sysml` and `.kerml` file of the workspace, in it and below it; without `--workspace`, the workspace is the file's own directory. The frontend transforms the file's verification cases, the definitions at its top level, and what they reach, and leaves the rest of the folder alone ([Language Support](language-support.mdx)). Keep the artifact directory outside the workspace, since the traces written there are SysML v2 files the next run would read.

## Writing a Verification Case

Requirements use three calculation definitions, which Semantifyr recognizes by their names:

<CodeBlock language="sysmlv2">{selectDeclarations(room, ['import', 'eventually', 'mustAlways', 'isStateActive'])}</CodeBlock>

`eventually` (short name `EF`) states that some execution reaches a situation, `mustAlways` (short name `AG`) that every execution stays in one, and `isStateActive` asks whether a state is active.

A verification case is a `verification def` whose subject is the system under verification and whose objective is a requirement over it:

<CodeBlock language="sysmlv2">{selectDeclarations(room, ['LampLitReachable'])}</CodeBlock>

To build a model and its cases step by step, see [Lesson: A Switch and a Lamp](./lesson.md).
