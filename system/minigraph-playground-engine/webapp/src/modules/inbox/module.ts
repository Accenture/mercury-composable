/**
 * The Inbox module's description, which the registry (`src/modules.ts`) lists. It is part of
 * the shell's chunk, so it imports nothing but the shell's types: the module's code is reached
 * through `load` alone.
 *
 * The module is the page of the ask-a-person protocol's Inbox dashboard: the questions that an
 * application asks a person, their answers and comments, the history and the transcripts. It
 * calls the Inbox Dashboard API under `/api/inbox/`, and exists in every environment where the
 * engine offers it.
 */
import type { UiModule } from '../../shell/api';

export const inbox: UiModule = {
  id: 'inbox',
  availability: 'always',
  entries: [
    { title: 'Inbox', route: '/inbox' },
  ],
  load: () => import('./index'),
};
