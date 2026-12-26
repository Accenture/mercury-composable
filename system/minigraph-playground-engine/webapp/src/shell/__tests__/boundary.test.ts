import { readdirSync, readFileSync } from 'node:fs';
import { posix } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * The module boundary (RFC-0024): a module stands alone.
 *
 * 1. A file of a module imports no file of another module.
 * 2. A file of a module imports one file of the shell, its interface `src/shell/api.ts`, and
 *    never the registry `src/modules.ts`.
 * 3. A kit (`src/kits/`) imports neither a module nor the shell.
 * 4. The shell and the registry import one file of a module, its description `module.ts`.
 * 5. A description imports types of the shell's interface and nothing else; the module's code
 *    is reached through `import()` alone, which is what makes it a chunk of its own.
 *
 * The rules are checked on the import statements of every source file under `src/`. No lint
 * dependency is added for it.
 *
 * A test of a whole page - the shell with a module on a stand-in for its server - is neither
 * the shell's nor a module's, and lives in `src/test/__tests__/`, which these rules leave free.
 */

interface Import {
  /** the module specifier as written */
  specifier: string;
  /** `import type` or `export type`, which the build erases */
  typeOnly: boolean;
  /** `import('...')`, which the build turns into a chunk of its own */
  dynamic: boolean;
}

const STATIC_IMPORT = /^[ \t]*(import|export)\s+(type\s+)?(?:[^'"`;]*?\sfrom\s+)?['"]([^'"]+)['"]/gm;
const DYNAMIC_IMPORT = /\bimport\(\s*['"]([^'"]+)['"]\s*\)/g;
const MOCKED_MODULE = /\bvi\.(?:mock|doMock|importActual|importMock)\(\s*['"]([^'"]+)['"]/g;

function importsOf(source: string): Import[] {
  const found: Import[] = [];
  for (const match of source.matchAll(STATIC_IMPORT)) {
    found.push({ specifier: match[3], typeOnly: match[2] !== undefined, dynamic: false });
  }
  for (const pattern of [DYNAMIC_IMPORT, MOCKED_MODULE]) {
    for (const match of source.matchAll(pattern)) {
      found.push({ specifier: match[1], typeOnly: false, dynamic: true });
    }
  }
  return found;
}

/** The file a relative specifier names, as a path from the web application's folder; null for a package. */
function targetOf(file: string, specifier: string): string | null {
  if (!specifier.startsWith('.')) {
    return null;
  }
  return posix.normalize(posix.join(posix.dirname(file), specifier.replace(/\?.*$/, '')));
}

function withoutExtension(path: string): string {
  return path.replace(/\.(tsx?|jsx?)$/, '');
}

/** `src/modules/<id>/...` gives `<id>`; any other path gives null. */
function moduleOf(path: string): string | null {
  return /^src\/modules\/([^/]+)\//.exec(path)?.[1] ?? null;
}

const SHELL_INTERFACE = 'src/shell/api';
const REGISTRY = 'src/modules';

function isDescription(path: string): boolean {
  return /^src\/modules\/[^/]+\/module$/.test(withoutExtension(path));
}

/** Every import that breaks a rule, as one line each. */
function boundaryViolations(sources: Record<string, string>): string[] {
  const violations: string[] = [];
  for (const [file, source] of Object.entries(sources)) {
    const owner = moduleOf(file);
    const inKit = file.startsWith('src/kits/');
    const inShell = file.startsWith('src/shell/') || withoutExtension(file) === REGISTRY;
    const description = isDescription(file);

    for (const { specifier, typeOnly, dynamic } of importsOf(source)) {
      const target = targetOf(file, specifier);
      if (target === null) {
        if (description) {
          violations.push(`${file}: a module's description imports the package '${specifier}'`);
        }
        continue;
      }
      const bare = withoutExtension(target);
      const targetModule = moduleOf(target);
      const toShell = target.startsWith('src/shell/');
      const toRegistry = bare === REGISTRY;

      if (owner !== null) {
        if (targetModule !== null && targetModule !== owner) {
          violations.push(`${file}: the module '${owner}' imports the module '${targetModule}' (${specifier})`);
        }
        if (toShell && bare !== SHELL_INTERFACE) {
          violations.push(`${file}: the module '${owner}' reaches into the shell past its interface (${specifier})`);
        }
        if (toRegistry) {
          violations.push(`${file}: the module '${owner}' imports the registry (${specifier})`);
        }
        if (description && !dynamic && !(typeOnly && bare === SHELL_INTERFACE)) {
          violations.push(`${file}: a module's description imports '${specifier}' statically`);
        }
      }
      if (inKit && (targetModule !== null || toShell || toRegistry)) {
        violations.push(`${file}: a kit imports a module or the shell (${specifier})`);
      }
      if (inShell && targetModule !== null && !isDescription(target)) {
        violations.push(`${file}: the shell imports the code of the module '${targetModule}' (${specifier})`);
      }
    }
  }
  return violations;
}

function sourceFiles(folder: string): string[] {
  return readdirSync(folder, { withFileTypes: true }).flatMap(entry => {
    const path = `${folder}/${entry.name}`;
    if (entry.isDirectory()) {
      return sourceFiles(path);
    }
    return /\.(ts|tsx)$/.test(entry.name) ? [path] : [];
  });
}

function readSources(): Record<string, string> {
  return Object.fromEntries(sourceFiles('src').map(file => [file, readFileSync(file, 'utf8')]));
}

describe('the module boundary - the check itself', () => {
  const description = "import type { UiModule } from '../../shell/api';\n"
    + "export const inbox: UiModule = { id: 'inbox', availability: 'always', entries: [], load: () => import('./index') };\n";

  it('accepts a module that keeps to itself, the shell\'s interface and the kits', () => {
    expect(boundaryViolations({
      'src/modules/inbox/module.ts': description,
      'src/modules/inbox/index.tsx': "import type { Shell } from '../../shell/api';\nimport List from './components/List';\n",
      'src/modules/inbox/components/List.tsx': "import { SERVICE_LINKS } from '../../../kits/serviceLinks';\nimport { useState } from 'react';\n",
      'src/modules.ts': "import { inbox } from './modules/inbox/module';\n",
      'src/shell/App.tsx': "import type { Shell } from './api';\nimport Home from './Home';\n",
      'src/kits/serviceLinks.ts': 'export const SERVICE_LINKS = [];\n',
    })).toEqual([]);
  });

  it('reports a module that imports another module', () => {
    expect(boundaryViolations({
      'src/modules/inbox/components/List.tsx': "import Toast from '../../playground/components/Toast';\n",
    })).toEqual([
      "src/modules/inbox/components/List.tsx: the module 'inbox' imports the module 'playground' (../../playground/components/Toast)",
    ]);
  });

  it('reports a module that imports another module for its types, or with import()', () => {
    expect(boundaryViolations({
      'src/modules/inbox/a.ts': "import type { WsPhase } from '../playground/contexts/WebSocketContext';\n",
      'src/modules/inbox/b.ts': "const later = () => import('../playground/index');\n",
      'src/modules/inbox/c.ts': "export { default } from '../playground/components/Toast';\n",
    })).toHaveLength(3);
  });

  it('reports a module that reaches into the shell past its interface, or imports the registry', () => {
    expect(boundaryViolations({
      'src/modules/inbox/index.tsx': "import Home from '../../shell/Home';\nimport { MODULES } from '../../modules';\n",
    })).toEqual([
      "src/modules/inbox/index.tsx: the module 'inbox' reaches into the shell past its interface (../../shell/Home)",
      "src/modules/inbox/index.tsx: the module 'inbox' imports the registry (../../modules)",
    ]);
  });

  it('reports a kit that imports a module or the shell', () => {
    expect(boundaryViolations({
      'src/kits/links.ts': "import { playground } from '../modules/playground/module';\nimport type { Shell } from '../shell/api';\n",
    })).toHaveLength(2);
  });

  it('reports a shell file or a registry that imports the code of a module', () => {
    expect(boundaryViolations({
      'src/shell/App.tsx': "import Playground from '../modules/playground/components/Playground';\n",
      'src/modules.ts': "import PlaygroundModule from './modules/playground/index';\n",
    })).toEqual([
      "src/shell/App.tsx: the shell imports the code of the module 'playground' (../modules/playground/components/Playground)",
      "src/modules.ts: the shell imports the code of the module 'playground' (./modules/playground/index)",
    ]);
  });

  it('reports a description that imports its module\'s code, a value of the shell or a package', () => {
    expect(boundaryViolations({
      'src/modules/inbox/module.ts': "import Inbox from './index';\n",
    })).toEqual(["src/modules/inbox/module.ts: a module's description imports './index' statically"]);
    expect(boundaryViolations({
      'src/modules/inbox/module.ts': "import { UI_CONFIG_PATH } from '../../shell/api';\n",
    })).toEqual(["src/modules/inbox/module.ts: a module's description imports '../../shell/api' statically"]);
    expect(boundaryViolations({
      'src/modules/inbox/module.ts': "import { lazy } from 'react';\n",
    })).toEqual(["src/modules/inbox/module.ts: a module's description imports the package 'react'"]);
  });

  it('holds a module\'s tests to the same rules, mocked modules included', () => {
    expect(boundaryViolations({
      'src/modules/inbox/__tests__/list.test.ts': "import { registerModules } from '../../../shell/registry';\n"
        + "vi.mock('../../playground/hooks/useToast', () => ({}));\n",
    })).toHaveLength(2);
  });
});

describe('the module boundary - this web application', () => {
  const sources = readSources();

  it('reads the source files of the shell, the registry, the kits and the modules', () => {
    const files = Object.keys(sources);
    expect(files).toContain('src/shell/api.ts');
    expect(files).toContain('src/modules.ts');
    expect(files).toContain('src/kits/serviceLinks.ts');
    expect(files).toContain('src/modules/playground/module.ts');
    expect(files.filter(file => file.startsWith('src/modules/playground/')).length).toBeGreaterThan(150);
    expect(files).toContain('src/modules/inbox/module.ts');
    expect(files.filter(file => file.startsWith('src/modules/inbox/')).length).toBeGreaterThan(15);
  });

  it('finds the imports that cross the boundary by its allowed doors', () => {
    const all = Object.entries(sources).flatMap(([file, source]) =>
      importsOf(source).map(found => ({ file, ...found, target: targetOf(file, found.specifier) })));
    // the Playground uses the shell's interface and a kit, and the registry its description
    expect(all.some(i => i.file.startsWith('src/modules/playground/') && i.target === 'src/shell/api')).toBe(true);
    expect(all.some(i => i.file.startsWith('src/modules/playground/') && i.target === 'src/kits/serviceLinks')).toBe(true);
    expect(all.some(i => i.file === 'src/modules.ts' && i.target === 'src/modules/playground/module')).toBe(true);
    expect(all.some(i => i.file === 'src/modules/playground/module.ts' && i.dynamic && i.target === 'src/modules/playground/index')).toBe(true);
    // the Inbox uses the shell's interface, and the registry its description
    expect(all.some(i => i.file.startsWith('src/modules/inbox/') && i.target === 'src/shell/api')).toBe(true);
    expect(all.some(i => i.file === 'src/modules.ts' && i.target === 'src/modules/inbox/module')).toBe(true);
    expect(all.some(i => i.file === 'src/modules/inbox/module.ts' && i.dynamic && i.target === 'src/modules/inbox/index')).toBe(true);
    // no module's file imports a file of the other
    expect(all.some(i => moduleOf(i.file) !== null && i.target !== null && moduleOf(i.target) !== null
      && moduleOf(i.target) !== moduleOf(i.file))).toBe(false);
  });

  it('has no import that breaks a rule', () => {
    expect(boundaryViolations(sources)).toEqual([]);
  });
});
