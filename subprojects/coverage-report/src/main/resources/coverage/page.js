/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

const pages = document.querySelectorAll("main > section");

const show = (address) => {
  const shown = document.getElementById(decodeURIComponent(address.slice(1))) ?? pages[0];
  for (const page of pages) {
    page.hidden = page !== shown;
  }
};

document.addEventListener("click", (event) => {
  const link = event.target.closest("a");
  if (link === null) {
    return;
  }
  event.preventDefault();
  show(link.hash);
  scrollTo(0, 0);
  try {
    history.pushState(null, "", link.hash);
  } catch {
    // a sandboxed preview refuses a new address
  }
});

addEventListener("popstate", () => show(location.hash));
show(location.hash);
