/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

// @vitest-environment jsdom

import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';

import SearchBar from '../theme/SearchBar';

afterEach(() => {
  cleanup();
});

it('a focus the package asks for after its index loaded does not take the focus from where the user went', async () => {
  render(
    <>
      <SearchBar />
      <button type="button">Next</button>
    </>,
  );
  const input = screen.getByRole('textbox');
  const next = screen.getByRole('button');
  next.focus();

  await new Promise<void>((resolve) => {
    setTimeout(() => {
      input.focus();
      resolve();
    });
  });

  expect(document.activeElement).toBe(next);
});

it('a focus asked for while the user presses a key goes through', () => {
  render(<SearchBar />);
  const input = screen.getByRole('textbox');
  document.addEventListener('keydown', () => {
    input.focus();
  }, { once: true });

  fireEvent.keyDown(document.body, { key: 'k' });

  expect(document.activeElement).toBe(input);
});
