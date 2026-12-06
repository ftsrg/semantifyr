/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

declare module '*.sysml' {
  const text: string;
  export default text;
}

// written by the page-models plugin of docusaurus.config.ts
declare module '@oxsts-lesson-stages/*' {
  import type { PageModel } from '@site/src/components/LiveEmbed';

  const stage: PageModel;
  export default stage;
}

declare module '@oxsts-examples/*' {
  import type { PageModel } from '@site/src/components/LiveEmbed';

  const example: PageModel;
  export default example;
}
