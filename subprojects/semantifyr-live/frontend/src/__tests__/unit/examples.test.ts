/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it } from 'vitest';
import {
  findExample,
  listedExamples,
  liveFlavors,
  type LiveFlavor,
} from '../../examples';
import { SYSML_FLAVOR_INFO } from '../../lib/session/sysmlBridge';
import { servedExamples } from '../../servedExamples';
import { servedFlavors } from '../fixtures/flavors';

const servedLiveFlavors = liveFlavors(servedFlavors);

function flavorOf(id: string): LiveFlavor {
  const flavor = servedLiveFlavors.find((candidate) => {
    return candidate.id === id;
  });
  if (flavor === undefined) {
    throw new Error(`no flavor ${id}`);
  }
  return flavor;
}

describe('liveFlavors', () => {
  it('keeps the served order and appends the client-only SysML flavor', () => {
    expect(servedLiveFlavors.map((flavor) => {
      return flavor.id;
    })).toEqual([
      'oxsts',
      'oxsts-with-gamma-library',
      'oxsts-with-sysml-library',
      'gamma',
      'sysml',
    ]);
  });

  it('takes the served fields of a flavor from the server', () => {
    expect(flavorOf('gamma')).toMatchObject(servedFlavors[3]!);
    expect(flavorOf('sysml')).toMatchObject(SYSML_FLAVOR_INFO);
  });

  it('gives a served flavor without bundled examples a blank one', () => {
    const flavors = liveFlavors([
      { ...servedFlavors[0]!, id: 'oxsts-with-another-library', library: 'another', libraryName: 'Another' },
    ]);

    expect(flavors[0].examples.map((example) => {
      return example.id;
    })).toEqual([
      'blank',
    ]);
  });

  it('lists only the SysML flavor when the server serves none', () => {
    expect(liveFlavors([]).map((flavor) => {
      return flavor.id;
    })).toEqual([
      'sysml',
    ]);
  });

  it('the sysml flavor offers the served SysML examples as SysML source', () => {
    const flavor = flavorOf('sysml');

    expect(flavor.languageId).toBe('sysml');
    expect(flavor.examples.map((example) => {
      return example.id;
    })).toEqual([
      ...servedExamples.sysml.map((example) => {
        return example.id;
      }),
      'blank',
    ]);
    expect(flavor.examples[0]?.code).toContain('verification def');
  });

  it('the blank Gamma model names its package, which a Gamma model must', () => {
    const gamma = flavorOf('gamma');
    expect(findExample(gamma, 'blank')?.code).toMatch(/^package \w+\n$/);
  });
});

describe('the served examples', () => {
  it('a library offers the compiled form of each example its language\'s menu lists', () => {
    for (const [flavorId, language] of [['oxsts-with-sysml-library', 'sysml'], ['oxsts-with-gamma-library', 'gamma']] as const) {
      const compiled = listedExamples(flavorOf(flavorId)).map((example) => {
        return example.id;
      });
      const listed = servedExamples[language].filter((example) => {
        return example.hidden !== true;
      }).map((example) => {
        return example.id;
      });
      expect(compiled).toEqual(listed);
    }
  });

  it('a hidden example opens by its address and the menu does not list it', () => {
    const sysml = flavorOf('sysml');

    expect(findExample(sysml, 'room')?.code).toContain('verification def');
    expect(listedExamples(sysml).map((example) => {
      return example.id;
    })).not.toContain('room');
  });
});
