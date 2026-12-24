/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type React from 'react';
import { useEffect, useRef } from 'react';
import SearchBar from '@theme-original/SearchBar';

// the package focuses the input when its index has loaded, which pulls back a user who has tabbed on meanwhile; only a call made while an event is handled goes through
export default function SearchBarWithoutFocusSteal(): React.JSX.Element {
  const container = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const input = container.current?.querySelector('input');
    if (input === null || input === undefined) {
      return;
    }
    const original = input.focus.bind(input);
    input.focus = (options) => {
      // eslint-disable-next-line @typescript-eslint/no-deprecated
      if (window.event !== undefined) {
        original(options);
      }
    };
    return () => {
      delete (input as { focus?: unknown }).focus;
    };
  }, []);

  return (
    <div ref={container} style={{ display: 'contents' }}>
      <SearchBar />
    </div>
  );
}
