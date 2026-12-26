import { Component, lazy, Suspense, type ComponentType, type LazyExoticComponent, type ReactNode } from 'react';
import type { Shell, UiModule } from './api';
import styles from './Home.module.css';

type ModuleComponent = LazyExoticComponent<ComponentType<{ shell: Shell }>>;

/**
 * One lazy component for each module, made the first time the module is shown. The module's
 * code is a chunk of its own, and it is fetched then - a page that never opens the module's
 * routes never fetches it.
 */
const components = new Map<string, ModuleComponent>();

function componentOf(module: UiModule): ModuleComponent {
  let component = components.get(module.id);
  if (!component) {
    component = lazy(module.load);
    components.set(module.id, component);
  }
  return component;
}

/** Forgets the loaded modules, so that a test starts from a page that has loaded none. */
export function forgetLoadedModules(): void {
  components.clear();
}

interface BoundaryState {
  failed: boolean;
}

/** Shows a notice in place of a module whose code could not be fetched or that failed to render. */
class ModuleBoundary extends Component<{ children: ReactNode }, BoundaryState> {
  state: BoundaryState = { failed: false };

  static getDerivedStateFromError(): BoundaryState {
    return { failed: true };
  }

  render() {
    if (!this.state.failed) {
      return this.props.children;
    }
    return (
      <div className={styles.notice} role="alert">
        <p>This page could not be loaded.</p>
        <button type="button" className={styles.button} onClick={() => window.location.reload()}>
          Reload
        </button>
      </div>
    );
  }
}

/** Renders a module, loading its code first when this is the first time. */
export default function ModuleHost({ module, shell }: { module: UiModule; shell: Shell }) {
  const Module = componentOf(module);
  return (
    <ModuleBoundary>
      <Suspense fallback={null}>
        <Module shell={shell} />
      </Suspense>
    </ModuleBoundary>
  );
}
