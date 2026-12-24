---
title: Try in VS Code
slug: /learn/vscode
sidebar_position: 2
description: Verify the cases of a Semantifyr or a Gamma model in VS Code.
---

# Try in VS Code

The VS Code extension lets you edit and verify Semantifyr and Gamma models in your workspace, using the backends installed on your machine. To install it, see [Install](install.md#the-vs-code-extension).

For SysML v2, install the [sysml-2ls extension](https://github.com/arminzavada/sysml-2ls/releases/latest) beside it. It compiles a SysML v2 model into a Semantifyr model.

Usage:

1. Open a folder that holds a `.semantifyr`, `.gamma`, or `.gcd` file. The *Testing* view lists the verification cases of its models.
2. Run a case from the *Testing* view. Its verdict is the test's result.
3. If a case has a witness, run **Show Witness** on its result to open the witness and the trace beside the model.
4. To verify with another [portfolio](../backends/portfolios-and-verdicts.mdx), run **Semantifyr: Choose Portfolio** from the Command Palette. A run or a validation left undecided because no backend of its portfolio is installed says how to install one.

Its settings are under Semantifyr in VS Code's settings.
