/**
 * The Playground module's description, which the registry (`src/modules.ts`) lists. It is part
 * of the shell's chunk, so it imports nothing but the shell's types: the module's code is
 * reached through `load` alone.
 *
 * The module is the MiniGraph playground and the JSON-Path playground - one component configured
 * twice, with one connection manager - and exists in development mode only. Its two routes are
 * the paths of `config/playgrounds.ts`, which a test holds equal to the entries here.
 */
import type { UiModule } from '../../shell/api';

export const playground: UiModule = {
  id: 'playground',
  availability: 'dev',
  entries: [
    { title: 'Minigraph', route: '/' },
    { title: 'JSON-Path', route: '/json-path' },
  ],
  load: () => import('./index'),
};
