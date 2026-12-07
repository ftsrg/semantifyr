/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import gammaManifest from '../build/imported/snippets/gamma/manifest.json';
import oxstsManifest from '../build/imported/snippets/oxsts/manifest.json';
import sysmlManifest from '../build/imported/snippets/sysml/manifest.json';

export type ExampleLanguage =
  | 'sysml'
  | 'gamma'
  | 'oxsts';

export interface ServedExample {
  id: string;
  file: string;
  label: string;
  description?: string;
  // a model its page runs, which live's menu does not list
  hidden?: true;
}

const PRESENTATION: Readonly<Record<string, Pick<ServedExample, 'label' | 'description' | 'hidden'>>> = {
  'level-crossing': {
    label: 'Level crossing',
    description: 'Two railway tracks cross a road at one barrier, which a controller lowers and lifts on the tracks\' reports.',
  },
  'crossroads': {
    label: 'Crossroads',
    description: 'Two traffic lights at a crossroads, cycled by one controller and interrupted by the police.',
  },
  'spacecraft': {
    label: 'Spacecraft',
    description: 'A spacecraft that sends its data to a ground station while it manages its battery.',
  },
  'landing-gear': {
    label: 'Landing gear',
    description: 'An aircraft\'s landing gear behind two bay doors, which a controller moves on the pilot\'s handle.',
  },
  'room': {
    label: 'Room',
    hidden: true,
  },
  'lift-step1': {
    label: 'Lift, step 1',
    description: 'A lift whose controller closes the door, waits, runs the motor for a while, then stops it and opens the door again.',
    hidden: true,
  },
  'lift-step2': {
    label: 'Lift, step 2',
    description: 'A lift whose controller closes the door, waits, runs the motor for a while, then stops it and opens the door again.',
    hidden: true,
  },
  'lift-step3': {
    label: 'Lift, step 3',
    description: 'The lift with a light curtain in its door: an obstacle in the closing door opens it again, and it retries two seconds later.',
    hidden: true,
  },
  'lift-step4': {
    label: 'Lift, step 4',
    description: 'The lift with a light curtain in its door: an obstacle in the closing door opens it again, and it retries two seconds later.',
    hidden: true,
  },
  'lift': {
    label: 'Lift',
    description: 'The lift whose controller starts the motor only once the door reports that it is closed.',
    hidden: true,
  },
  'modeling-and-verification': {
    label: 'Lesson 1: Modeling and Verification',
    description: 'A junction of two roads, each with a traffic light and a sensor for waiting cars, modelled directly in one class.',
  },
  'semantic-libraries': {
    label: 'Lesson 2: Semantic Libraries',
    description: 'A small statechart library of states, transitions and guards, and the junction with a crosswalk written as data on it.',
  },
  'semantic-variants': {
    label: 'Lesson 3: Semantic Variants',
    description: 'A small statechart library on which every part of a system steps in every step, all at once, each reacting to the state before the step.',
  },
  'extending-the-library': {
    label: 'Lesson 4: Extending the Library',
    description: 'A statechart library extended with time: a state counts the steps since it was entered and a transition waits for its minimum.',
  },
};

function idOf(file: string): string {
  return file
    .slice(0, file.lastIndexOf('.'))
    .replace(/([a-z0-9])([A-Z])/g, '$1-$2')
    .replaceAll('_', '-')
    .toLowerCase();
}

function examplesOf(manifest: { models: readonly { file: string }[] }): ServedExample[] {
  return manifest.models.map((model) => {
    const id = idOf(model.file);
    const presentation = PRESENTATION[id];
    if (presentation === undefined) {
      throw new Error(`live has no label for the served example ${model.file}`);
    }
    return { id, file: model.file, ...presentation };
  });
}

export const servedExamples: Readonly<Record<ExampleLanguage, readonly ServedExample[]>> = {
  sysml: examplesOf(sysmlManifest),
  gamma: examplesOf(gammaManifest),
  oxsts: examplesOf(oxstsManifest),
};
