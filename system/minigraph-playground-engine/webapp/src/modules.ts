/**
 * The registry: every module of the bundle. A module is a folder under `src/modules/` whose
 * `module.ts` describes it; adding one is that folder and one line here. Only the description
 * is imported - a module's code is a chunk of its own that the shell loads when one of the
 * module's routes is first opened.
 */
import type { UiModule } from './shell/api';
import { inbox } from './modules/inbox/module';
import { playground } from './modules/playground/module';

export const MODULES: readonly UiModule[] = [
  playground,
  inbox,
];
