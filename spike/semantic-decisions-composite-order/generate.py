import pathlib

root = pathlib.Path(__file__).parent


def assign(name, digit):
    return {"kind": "assign", "name": name, "digit": digit}


def send(name):
    return {"kind": "send", "name": name}


def composite(name, children, successions):
    return {"kind": "composite", "name": name, "children": children, "successions": successions}


cases = {
    "case1": composite("action", [assign("a", 1), assign("b", 2), assign("c", 3)], []),
    "case2": composite("action", [assign("c", 3), assign("b", 2), assign("a", 1)], [("a", "b"), ("b", "c")]),
    "case3": composite("action", [assign("d", 4), assign("c", 3), assign("b", 2), assign("a", 1)], [("a", "b"), ("a", "c"), ("b", "d"), ("c", "d")]),
    "case4": composite("action", [assign("x", 1), assign("y", 2), assign("z", 3)], [("y", "x")]),
    "case5": composite(
        "action",
        [
            assign("b", 4),
            composite("inner", [assign("r", 3), assign("q", 2), assign("t", 5)], [("q", "r")]),
            assign("a", 1),
        ],
        [("a", "inner"), ("inner", "b")],
    ),
    "case6": composite(
        "action",
        [assign("c1", 1), assign("c2", 2), assign("c3", 3), send("c4"), assign("c5", 5), assign("c6", 6), assign("c7", 7), assign("c8", 8)],
        [("c3", "c1"), ("c5", "c2"), ("c8", "c6"), ("c1", "c7")],
    ),
    "case7": composite("action", [assign("a", 1), assign("b", 2), assign("c", 3)], [("a", "b"), ("b", "a")]),
}


def sorted_children(node):
    remaining = list(node["children"])
    ordered = []
    while remaining:
        names = [child["name"] for child in remaining]
        ready = [child for child in remaining if not any(later == child["name"] and earlier in names for earlier, later in node["successions"])]
        if not ready:
            return None
        ordered.append(ready[0])
        remaining.remove(ready[0])
    return ordered


def ranks(node):
    predecessors = {child["name"]: set() for child in node["children"]}
    for earlier, later in node["successions"]:
        predecessors[later].add(earlier)
    changed = True
    while changed:
        changed = False
        for name in predecessors:
            for predecessor in list(predecessors[name]):
                added = predecessors[predecessor] - predecessors[name]
                if added:
                    predecessors[name] |= added
                    changed = True
    return {name: len(found) for name, found in predecessors.items()}


def run_order(node, shape):
    children = node["children"]
    if shape == "today":
        children = sorted_children(node)
        if children is None:
            return None
    if shape == "rank":
        rank_of = ranks(node)
        children = sorted(children, key=lambda child: rank_of[child["name"]])
    result = []
    for child in children:
        if child["kind"] == "assign":
            result.append(child["digit"])
        if child["kind"] == "composite":
            inner = run_order(child, shape)
            if inner is None:
                return None
            result.extend(inner)
    return result


def value(digits):
    result = 0
    for digit in digits:
        result = result * 10 + digit
    return result


def emit_child(child, shape, indent, holder_feature):
    pad = " " * indent
    lines = []
    if child["kind"] == "assign":
        lines.append(f"{pad}contains {child['name']}: AssignmentAction subsets {holder_feature} {{")
        lines.append(f"{pad}    redefine refers attribute: Attribute = order")
        lines.append(f"{pad}    redefine contains expression: PlusOperatorExpression {{")
        lines.append(f"{pad}        redefine contains left: MultiplicationOperatorExpression {{")
        lines.append(f"{pad}            redefine contains left: AttributeReferenceExpression {{")
        lines.append(f"{pad}                redefine refers attribute: Attribute = order")
        lines.append(f"{pad}            }}")
        lines.append(f"{pad}            redefine contains right: LiteralIntegerExpression {{")
        lines.append(f"{pad}                redefine refers value: int = 10")
        lines.append(f"{pad}            }}")
        lines.append(f"{pad}        }}")
        lines.append(f"{pad}        redefine contains right: LiteralIntegerExpression {{")
        lines.append(f"{pad}            redefine refers value: int = {child['digit']}")
        lines.append(f"{pad}        }}")
        lines.append(f"{pad}    }}")
    if child["kind"] == "send":
        lines.append(f"{pad}contains {child['name']}: SendItemAction subsets {holder_feature} {{")
        lines.append(f"{pad}    redefine refers viaPort: Port = output")
        lines.append(f"{pad}    redefine refers payload: Item = global_Signal")
    if child["kind"] == "composite":
        lines.append(f"{pad}contains {child['name']}: CompositeAction subsets {holder_feature} {{")
        lines.extend(emit_body(child, shape, indent + 4))
    return lines


def emit_body(node, shape, indent):
    pad = " " * indent
    lines = []
    children = node["children"] if shape != "today" else sorted_children(node)
    rank_of = ranks(node)
    if shape == "rank":
        last_rank = max(rank_of.values(), default=0)
        lines.append(f"{pad}redefine refers lastRank: int = {last_rank}")
    for child in children:
        child_lines = emit_child(child, shape, indent, "children")
        if shape == "rank":
            child_lines.append(f"{pad}    redefine refers rank: int = {rank_of[child['name']]}")
        child_lines.append(f"{pad}}}")
        lines.extend(child_lines)
    if shape != "today":
        for index, (earlier, later) in enumerate(node["successions"], start=1):
            lines.append(f"{pad}contains succession{index}: Succession subsets successions {{")
            lines.append(f"{pad}    redefine refers earlier: Action = {earlier}")
            lines.append(f"{pad}    redefine refers later: Action = {later}")
            lines.append(f"{pad}}}")
    return lines


def emit_model(name, node, shape):
    lines = [
        f"package spike::order::{name}",
        "",
        "import semantifyr::sysml::expressions",
        "import semantifyr::sysml::attributes",
        "import semantifyr::sysml::states",
        "import semantifyr::sysml::parts",
        "import semantifyr::sysml::ports",
        "import semantifyr::sysml::items",
        "import semantifyr::sysml::actions",
        "import semantifyr::sysml::verification",
        "",
        "class Signal : Item",
        "",
        "global containment global_Signal: Signal[1]",
        "",
        "class SignalOut : NormalPort",
        "",
        "class System : Part {",
        "    contains order: IntegerAttribute subsets attributes {",
        "        redefine contains initialValue: LiteralIntegerExpression {",
        "            redefine refers value: int = 0",
        "        }",
        "    }",
        "    contains output: SignalOut subsets ports",
        "    contains Behaviour: ExhibitedState redefines exhibitState {",
        "        contains Idle: State subsets states",
        "        contains Done: State subsets states",
        "        contains initial1: Transition subsets transitions {",
        "            redefine refers from: StateNode = start",
        "            redefine refers to: StateNode = Idle",
        "        }",
        "        contains transition1: Transition subsets transitions {",
        "            redefine refers from: StateNode = Idle",
        "            redefine refers to: StateNode = Done",
        "            redefine contains action: CompositeAction {",
    ]
    lines.extend(emit_body(node, shape, 16))
    lines.extend([
        "            }",
        "        }",
        "    }",
        "}",
        "",
    ])
    today = run_order(node, "today")
    if today is not None:
        lines.extend(emit_case(f"{name}TodaysOrder", f"AG (system.order.value == 0 || system.order.value == {value(today)})"))
    if name == "case7":
        lines.extend(emit_case(f"{name}Runs", "EF (system.order.value != 0)"))
        lines.extend(emit_case(f"{name}SkipsTheCycle", "AG (system.order.value == 0 || system.order.value == 3)"))
    if name == "case6":
        lines.extend(emit_case(f"{name}Reached", f"EF (system.order.value == {value(today)})"))
    return "\n".join(lines)


def emit_case(name, prop):
    return [
        "@VerificationCase",
        f"class {name[0].upper()}{name[1:]} : VerificationCaseDefinition {{",
        "    contains system: System[1] redefines subject",
        "    redefine prop {",
        f"        return {prop}",
        "    }",
        "}",
        "",
    ]


for name, node in cases.items():
    for shape in ["today", "written", "rank"]:
        if shape == "today" and run_order(node, "today") is None:
            continue
        directory = root / "cases" / shape
        directory.mkdir(parents=True, exist_ok=True)
        (directory / f"{name}.semantifyr").write_text(emit_model(name, node, shape))
    print(name, "today", run_order(node, "today"), "rank", run_order(node, "rank"), "ranks", ranks(node))
