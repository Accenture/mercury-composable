import type { ModuleEntry, ShellEntry, UiConfig, UiModule } from './api';

/**
 * The modules that this page registers: a module whose availability is `dev` needs the
 * engine's development mode, every module must be among those the engine offers, and a
 * module's own condition, when it has one, must hold.
 */
export function registerModules(all: readonly UiModule[], config: UiConfig): UiModule[] {
  return all.filter(module =>
    (module.availability === 'always' || config.dev)
    && config.modules.includes(module.id)
    && (module.offered?.(config) ?? true));
}

/** true when the path is the entry's route or lies below it; the root route matches itself alone. */
export function entryMatches(entry: ModuleEntry, pathname: string): boolean {
  if (entry.route === '/') {
    return pathname === '/';
  }
  return pathname === entry.route || pathname.startsWith(`${entry.route}/`);
}

/** What the shell shows for a path. */
export type ShellView =
  | { kind: 'module'; module: UiModule }
  | { kind: 'home' }
  | { kind: 'redirect'; to: '/' };

/**
 * The view for a path: the registered module that has an entry there; the home view at the
 * root when no module has its entry there; and for any other path the way back to the root.
 */
export function resolveView(pathname: string, modules: readonly UiModule[]): ShellView {
  const module = modules.find(candidate => candidate.entries.some(entry => entryMatches(entry, pathname)));
  if (module) {
    return { kind: 'module', module };
  }
  return pathname === '/' ? { kind: 'home' } : { kind: 'redirect', to: '/' };
}

/** The id under which the shell lists its own home view among the page's views. */
export const HOME_VIEW = 'home';

/**
 * Every view that the page offers, for a module's own navigation: the views of the registered
 * modules, in their order, and before them the home view when it is what the root shows.
 */
export function shellEntries(modules: readonly UiModule[]): ShellEntry[] {
  const entries = modules.flatMap(module => module.entries.map(entry => ({ ...entry, module: module.id })));
  if (entries.some(entry => entry.route === '/')) {
    return entries;
  }
  return [{ module: HOME_VIEW, title: 'Home', route: '/' }, ...entries];
}
