import { BrowserRouter, Navigate, useLocation } from 'react-router';
import type { Shell, UiConfig, UiModule } from './api';
import Home from './Home';
import ModuleHost from './ModuleHost';
import { registerModules, resolveView, shellEntries } from './registry';
import { makeRequest } from './request';
import { makeEvents } from './stream';

// One request helper and one stream helper for the page: a module may hold them in an effect.
const request = makeRequest();
const events = makeEvents(request);

interface AppProps {
  /** what the engine reported when the page started */
  config: UiConfig;
  /** every module of the bundle, as the registry lists them */
  modules: readonly UiModule[];
}

/**
 * The view for the current path. A module stays mounted while the path stays on its routes:
 * the host is keyed by the module, so moving between two views of one module keeps what the
 * module holds - the Playground's connections, for one.
 */
function ShellView({ shell, modules }: { shell: Shell; modules: readonly UiModule[] }) {
  const { pathname } = useLocation();
  const view = resolveView(pathname, modules);
  if (view.kind === 'module') {
    return <ModuleHost key={view.module.id} module={view.module} shell={shell} />;
  }
  if (view.kind === 'home') {
    return <Home name={shell.config.name} entries={modules.flatMap(module => module.entries)} />;
  }
  return <Navigate to={view.to} replace />;
}

/**
 * The shell: it registers the modules that the engine offers and shows the view for the path.
 * To add a module, add its folder under `src/modules/` and one line to `src/modules.ts`.
 */
export default function App({ config, modules }: AppProps) {
  const registered = registerModules(modules, config);
  const shell: Shell = { config, entries: shellEntries(registered), request, events };
  return (
    <BrowserRouter>
      <ShellView shell={shell} modules={registered} />
    </BrowserRouter>
  );
}
