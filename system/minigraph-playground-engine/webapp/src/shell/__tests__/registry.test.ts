import { describe, expect, it } from 'vitest';
import type { UiConfig, UiModule } from '../api';
import { entryMatches, registerModules, resolveView } from '../registry';

const load = async () => ({ default: () => null });

const playground: UiModule = {
  id: 'playground',
  availability: 'dev',
  entries: [{ title: 'Minigraph', route: '/' }, { title: 'JSON-Path', route: '/json-path' }],
  load,
};

const inbox: UiModule = {
  id: 'inbox',
  availability: 'always',
  entries: [{ title: 'Inbox', route: '/inbox' }],
  load,
};

function config(overrides: Partial<UiConfig>): UiConfig {
  return { dev: false, name: '', panelName: '', modules: [], ...overrides };
}

describe('registerModules', () => {
  it('registers a development module only in development mode', () => {
    expect(registerModules([playground], config({ dev: true, modules: ['playground'] }))).toEqual([playground]);
    expect(registerModules([playground], config({ dev: false, modules: ['playground'] }))).toEqual([]);
  });

  it('registers only what the engine offers', () => {
    expect(registerModules([playground, inbox], config({ dev: true, modules: [] }))).toEqual([]);
    expect(registerModules([playground, inbox], config({ dev: true, modules: ['inbox'] }))).toEqual([inbox]);
    expect(registerModules([playground, inbox], config({ dev: false, modules: ['playground', 'inbox'] })))
      .toEqual([inbox]);
  });

  it("applies a module's own condition", () => {
    const conditional: UiModule = { ...inbox, offered: cfg => cfg.name === 'with-inbox' };
    expect(registerModules([conditional], config({ modules: ['inbox'], name: 'with-inbox' }))).toEqual([conditional]);
    expect(registerModules([conditional], config({ modules: ['inbox'], name: 'other' }))).toEqual([]);
  });

  it('keeps the order of the registry', () => {
    expect(registerModules([inbox, playground], config({ dev: true, modules: ['playground', 'inbox'] })))
      .toEqual([inbox, playground]);
  });
});

describe('entryMatches', () => {
  it('matches the root route by itself alone', () => {
    expect(entryMatches({ title: 'Minigraph', route: '/' }, '/')).toBe(true);
    expect(entryMatches({ title: 'Minigraph', route: '/' }, '/json-path')).toBe(false);
  });

  it('matches a route and every path below it, and no path that only starts alike', () => {
    const entry = { title: 'Inbox', route: '/inbox' };
    expect(entryMatches(entry, '/inbox')).toBe(true);
    expect(entryMatches(entry, '/inbox/')).toBe(true);
    expect(entryMatches(entry, '/inbox/question/42')).toBe(true);
    expect(entryMatches(entry, '/inboxes')).toBe(false);
    expect(entryMatches(entry, '/')).toBe(false);
  });
});

describe('resolveView', () => {
  it('shows the module that has an entry at the path', () => {
    expect(resolveView('/', [playground, inbox])).toEqual({ kind: 'module', module: playground });
    expect(resolveView('/json-path', [playground, inbox])).toEqual({ kind: 'module', module: playground });
    expect(resolveView('/inbox/question/42', [playground, inbox])).toEqual({ kind: 'module', module: inbox });
  });

  it('shows the home view at the root when no module has its entry there', () => {
    expect(resolveView('/', [])).toEqual({ kind: 'home' });
    expect(resolveView('/', [inbox])).toEqual({ kind: 'home' });
  });

  it('leads any other path back to the root', () => {
    expect(resolveView('/json-path', [])).toEqual({ kind: 'redirect', to: '/' });
    expect(resolveView('/nowhere', [playground, inbox])).toEqual({ kind: 'redirect', to: '/' });
  });
});
