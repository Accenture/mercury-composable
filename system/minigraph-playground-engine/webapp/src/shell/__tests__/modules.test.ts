import { describe, expect, it } from 'vitest';
import { MODULES } from '../../modules';
import { playground } from '../../modules/playground/module';
import { registerModules, resolveView } from '../registry';

describe('the registry of this bundle', () => {
  it('lists the Playground', () => {
    expect(MODULES).toEqual([playground]);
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
});
