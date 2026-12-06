/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import oxstsManifest from '../build/imported/snippets/oxsts/manifest.json';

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

const OXSTS_PRESENTATION: Readonly<Record<string, Pick<ServedExample, 'label' | 'description'>>> = {
  'level-crossing': {
    label: 'Level crossing',
    description: 'Two railway tracks cross a road at one barrier, which a controller lowers and lifts on the tracks\' reports.',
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

function oxstsExamples(): ServedExample[] {
  return oxstsManifest.models.map((model) => {
    const id = model.file.replace(/\.semantifyr$/, '');
    const presentation = OXSTS_PRESENTATION[id];
    if (presentation === undefined) {
      throw new Error(`live has no label for the served example ${model.file}`);
    }
    return { id, file: model.file, ...presentation };
  });
}

export const servedExamples: Readonly<Record<ExampleLanguage, readonly ServedExample[]>> = {
  sysml: [
    {
      id: 'level-crossing',
      file: 'level_crossing.sysml',
      label: 'Level crossing',
      description: 'Two railway tracks cross a road at one barrier, which a controller lowers and lifts on the tracks\' reports.',
    },
    {
      id: 'crossroads',
      file: 'crossroads.sysml',
      label: 'Crossroads',
      description: 'Two traffic lights at a crossroads, cycled by one controller and interrupted by the police.',
    },
    {
      id: 'spacecraft',
      file: 'spacecraft.sysml',
      label: 'Spacecraft',
      description: 'A spacecraft that sends its data to a ground station while it manages its battery.',
    },
    {
      id: 'landing-gear',
      file: 'landing_gear.sysml',
      label: 'Landing gear',
      description: 'An aircraft\'s landing gear behind two bay doors, which a controller moves on the pilot\'s handle.',
    },
    {
      id: 'room',
      file: 'room.sysml',
      label: 'Room',
      hidden: true,
    },
  ],
  gamma: [
    {
      id: 'lift-step1',
      file: 'LiftStep1.gamma',
      label: 'Lift, step 1',
      description: 'A lift whose controller closes the door, waits, runs the motor for a while, then stops it and opens the door again.',
      hidden: true,
    },
    {
      id: 'lift-step2',
      file: 'LiftStep2.gamma',
      label: 'Lift, step 2',
      description: 'A lift whose controller closes the door, waits, runs the motor for a while, then stops it and opens the door again.',
      hidden: true,
    },
    {
      id: 'lift-step3',
      file: 'LiftStep3.gamma',
      label: 'Lift, step 3',
      description: 'The lift with a light curtain in its door: an obstacle in the closing door opens it again, and it retries two seconds later.',
      hidden: true,
    },
    {
      id: 'lift-step4',
      file: 'LiftStep4.gamma',
      label: 'Lift, step 4',
      description: 'The lift with a light curtain in its door: an obstacle in the closing door opens it again, and it retries two seconds later.',
      hidden: true,
    },
    {
      id: 'lift',
      file: 'Lift.gamma',
      label: 'Lift',
      description: 'The lift whose controller starts the motor only once the door reports that it is closed.',
      hidden: true,
    },
    {
      id: 'level-crossing',
      file: 'LevelCrossing.gamma',
      label: 'Level crossing',
      description: 'Two railway tracks cross a road at one barrier, which a controller lowers and lifts on the tracks\' reports.',
    },
    {
      id: 'crossroads',
      file: 'Crossroads.gamma',
      label: 'Crossroads',
      description: 'Two traffic lights at a crossroads, cycled by one controller and interrupted by the police.',
    },
    {
      id: 'spacecraft',
      file: 'Spacecraft.gamma',
      label: 'Spacecraft',
      description: 'A spacecraft that sends its data to a ground station while it manages its battery.',
    },
    {
      id: 'landing-gear',
      file: 'LandingGear.gamma',
      label: 'Landing gear',
      description: 'An aircraft\'s landing gear behind its bay doors, which a controller moves on the pilot\'s handle.',
    },
  ],
  oxsts: oxstsExamples(),
};
