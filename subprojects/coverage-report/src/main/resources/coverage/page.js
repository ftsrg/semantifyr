/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

const { cases, sets } = JSON.parse(document.getElementById("cases").textContent);

const textOf = (tag, text) => {
  const element = document.createElement(tag);
  element.textContent = text;
  return element;
};

const listOf = (button) => {
  const panel = document.createElement("div");
  panel.className = "note reached-by";
  const shown = sets[button.dataset.set].map((index) => cases[index]);
  for (const [suite, ofSuite] of Map.groupBy(shown, (one) => one.suite)) {
    panel.append(textOf("strong", `${suite}, ${button.title.split(" by ")[0].toLowerCase()} by ${ofSuite.length}`));
    const list = document.createElement("ul");
    for (const one of ofSuite) {
      const item = textOf("li", one.name.split("::").pop());
      item.append(textOf("span", one.model));
      list.append(item);
    }
    panel.append(list);
  }
  return panel;
};

document.addEventListener("click", (event) => {
  const button = event.target.closest("button.cases");
  if (button === null) {
    return;
  }
  const line = button.parentElement;
  const open = line.querySelector(".reached-by");
  button.setAttribute("aria-expanded", String(open === null));
  if (open === null) {
    line.append(listOf(button));
  } else {
    open.remove();
  }
});
