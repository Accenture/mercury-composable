import { describe, expect, it } from 'vitest';
import { MODULES } from '../../modules';
import { inbox } from '../../modules/inbox/module';
import { playground } from '../../modules/playground/module';
import { registerModules, resolveView, shellEntries } from '../registry';

describe('the registry of this bundle', () => {
  it('lists the Playground and the Inbox', () => {
    expect(MODULES).toEqual([playground, inbox]);
  });

  it('gives every module an id of its own and routes that no other module has', () => {
    const ids = MODULES.map(module => module.id);
    expect(new Set(ids).size).toBe(ids.length);
    const routes = MODULES.flatMap(module => module.entries.map(entry => entry.route));
    expect(new Set(routes).size).toBe(routes.length);
    for (const route of routes) {
      expect(route === '/' || /^\/[^/].*[^/]$/.test(route)).toBe(true);
    }
  });

  it('registers the Playground in development mode alone, when the engine offers it', () => {
    const offered = { name: '', panelName: '', modules: ['playground'] };
    expect(registerModules(MODULES, { ...offered, dev: true })).toEqual([playground]);
    expect(registerModules(MODULES, { ...offered, dev: false })).toEqual([]);
    expect(registerModules(MODULES, { ...offered, dev: true, modules: [] })).toEqual([]);
  });

  it('shows the Playground at its two routes in development and the home view outside it', () => {
    const dev = registerModules(MODULES, { dev: true, name: '', panelName: '', modules: ['playground'] });
    expect(resolveView('/', dev)).toEqual({ kind: 'module', module: playground });
    expect(resolveView('/json-path', dev)).toEqual({ kind: 'module', module: playground });
    const production = registerModules(MODULES, { dev: false, name: '', panelName: '', modules: [] });
    expect(resolveView('/', production)).toEqual({ kind: 'home' });
    expect(resolveView('/json-path', production)).toEqual({ kind: 'redirect', to: '/' });
  });

  it('registers the Inbox in every environment, where the engine offers it', () => {
    const offered = { name: '', panelName: '', modules: ['playground', 'inbox'] };
    expect(registerModules(MODULES, { ...offered, dev: false })).toEqual([inbox]);
    expect(registerModules(MODULES, { ...offered, dev: true })).toEqual([playground, inbox]);
    expect(registerModules(MODULES, { ...offered, dev: true, modules: ['playground'] })).toEqual([playground]);
  });

  it('shows the Inbox at its route and below it, and never takes a route of the Playground', () => {
    const production = registerModules(MODULES, { dev: false, name: '', panelName: '', modules: ['inbox'] });
    expect(resolveView('/inbox', production)).toEqual({ kind: 'module', module: inbox });
    expect(resolveView('/inbox/messages/7f3a', production)).toEqual({ kind: 'module', module: inbox });
    expect(resolveView('/', production)).toEqual({ kind: 'home' });
    expect(resolveView('/inboxes', production)).toEqual({ kind: 'redirect', to: '/' });
    const dev = registerModules(MODULES, { dev: true, name: '', panelName: '', modules: ['playground', 'inbox'] });
    expect(resolveView('/', dev)).toEqual({ kind: 'module', module: playground });
    expect(resolveView('/inbox/history', dev)).toEqual({ kind: 'module', module: inbox });
  });

  it('tells a module the page\'s views: the home view where the root shows it, then each module\'s', () => {
    const production = registerModules(MODULES, { dev: false, name: '', panelName: '', modules: ['inbox'] });
    expect(shellEntries(production)).toEqual([
      { module: 'home', title: 'Home', route: '/' },
      { module: 'inbox', title: 'Inbox', route: '/inbox' },
    ]);
    const dev = registerModules(MODULES, { dev: true, name: '', panelName: '', modules: ['playground', 'inbox'] });
    expect(shellEntries(dev)).toEqual([
      { module: 'playground', title: 'Minigraph', route: '/' },
      { module: 'playground', title: 'JSON-Path', route: '/json-path' },
      { module: 'inbox', title: 'Inbox', route: '/inbox' },
    ]);
    expect(shellEntries([])).toEqual([{ module: 'home', title: 'Home', route: '/' }]);
  });
});
