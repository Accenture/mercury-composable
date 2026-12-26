// @vitest-environment happy-dom

import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useEffect } from 'react';
import { Link } from 'react-router';
import type { Shell, UiConfig, UiModule } from '../api';
import App from '../App';
import { DEFAULT_APPLICATION_NAME } from '../Home';
import { forgetLoadedModules } from '../ModuleHost';
import { MODULES } from '../../modules';

const mounts = vi.fn();
const unmounts = vi.fn();

/** A stand-in for a module with two views: it says where it is and what the shell handed it. */
function TwoViews({ shell }: { shell: Shell }) {
  useEffect(() => {
    mounts();
    return () => { unmounts(); };
  }, []);
  return (
    <div>
      <p>two views of {shell.config.name}</p>
      <Link to="/second">to the second view</Link>
      <Link to="/nowhere">to no view</Link>
    </div>
  );
}

function twoViews(): UiModule & { load: ReturnType<typeof vi.fn> } {
  return {
    id: 'two-views',
    availability: 'dev',
    entries: [{ title: 'First', route: '/' }, { title: 'Second', route: '/second' }],
    load: vi.fn(async () => ({ default: TwoViews })),
  };
}

function away(): UiModule & { load: ReturnType<typeof vi.fn> } {
  return {
    id: 'away',
    availability: 'always',
    entries: [{ title: 'Away', route: '/away' }],
    load: vi.fn(async () => ({ default: () => <p>the away view</p> })),
  };
}

function config(overrides: Partial<UiConfig>): UiConfig {
  return { dev: false, name: '', panelName: '', modules: [], ...overrides };
}

function openAt(path: string): void {
  window.history.pushState({}, '', path);
}

beforeEach(() => {
  openAt('/');
  mounts.mockClear();
  unmounts.mockClear();
});

afterEach(() => {
  cleanup();
  forgetLoadedModules();
  vi.restoreAllMocks();
});

describe('the shell outside development', () => {
  it('shows the home view with the application name and the service endpoints', () => {
    const module = twoViews();
    render(<App config={config({ name: 'order-service', modules: [] })} modules={[module]} />);

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('order-service');
    expect(document.title).toBe('order-service');
    const endpoints = screen.getByRole('navigation', { name: 'Service endpoints' });
    expect(Array.from(endpoints.querySelectorAll('a')).map(a => a.getAttribute('href')))
      .toEqual(['/info', '/info/lib', '/info/routes', '/health', '/env']);
    expect(screen.queryByRole('navigation', { name: 'Views' })).toBeNull();
  });

  it('never loads a development module, even when the engine names it', () => {
    const module = twoViews();
    render(<App config={config({ dev: false, modules: ['two-views'] })} modules={[module]} />);

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe(DEFAULT_APPLICATION_NAME);
    expect(module.load).not.toHaveBeenCalled();
  });

  it('opens no WebSocket and loads nothing with the modules of the bundle', () => {
    const sockets = vi.fn();
    vi.stubGlobal('WebSocket', sockets);
    try {
      render(<App config={config({ dev: false, name: 'order-service', modules: [] })} modules={MODULES} />);
      expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('order-service');
      expect(sockets).not.toHaveBeenCalled();
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('leads a path of no registered module back to the home view', () => {
    openAt('/second');
    const module = twoViews();
    render(<App config={config({ modules: [] })} modules={[module]} />);

    expect(window.location.pathname).toBe('/');
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe(DEFAULT_APPLICATION_NAME);
    expect(module.load).not.toHaveBeenCalled();
  });

  it('lists the views of a registered module that has no entry at the root', async () => {
    const module = away();
    render(<App config={config({ name: 'order-service', modules: ['away'] })} modules={[module]} />);

    const views = screen.getByRole('navigation', { name: 'Views' });
    expect(Array.from(views.querySelectorAll('a')).map(a => a.textContent)).toEqual(['Away']);
    expect(module.load).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('link', { name: 'Away' }));
    expect(await screen.findByText('the away view')).toBeTruthy();
    expect(window.location.pathname).toBe('/away');
    expect(module.load).toHaveBeenCalledTimes(1);
  });
});

describe('the shell in development', () => {
  it('loads a module when its route is opened and hands it what the engine reported', async () => {
    const module = twoViews();
    render(<App config={config({ dev: true, name: 'playground', modules: ['two-views'] })} modules={[module]} />);

    expect(await screen.findByText('two views of playground')).toBeTruthy();
    expect(module.load).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('heading', { level: 1 })).toBeNull();
  });

  it('hands a module the page\'s views, and one request and one stream helper for the page\'s life', async () => {
    const handed: Shell[] = [];
    const module: UiModule = {
      ...twoViews(),
      load: async () => ({
        default: ({ shell }: { shell: Shell }) => {
          handed.push(shell);
          return <Link to="/second">on</Link>;
        },
      }),
    };
    const fetched = vi.fn(async () => new Response('{}'));
    vi.stubGlobal('fetch', fetched);
    try {
      render(<App config={config({ dev: true, modules: ['two-views', 'away'] })} modules={[module, away()]} />);
      fireEvent.click(await screen.findByRole('link', { name: 'on' }));

      expect(handed[0].entries).toEqual([
        { module: 'two-views', title: 'First', route: '/' },
        { module: 'two-views', title: 'Second', route: '/second' },
        { module: 'away', title: 'Away', route: '/away' },
      ]);
      await handed[0].request('/api/inbox/config', { headers: { Accept: 'application/json' } });
      expect(fetched).toHaveBeenCalledWith('/api/inbox/config', { credentials: 'same-origin', headers: { Accept: 'application/json' } });
      const last = handed[handed.length - 1];
      expect(last.request).toBe(handed[0].request);
      expect(last.events).toBe(handed[0].events);
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('keeps a module mounted while the path moves between its views', async () => {
    const module = twoViews();
    render(<App config={config({ dev: true, name: 'playground', modules: ['two-views'] })} modules={[module]} />);
    await screen.findByText('two views of playground');
    expect(mounts).toHaveBeenCalledTimes(1);

    fireEvent.click(screen.getByRole('link', { name: 'to the second view' }));

    expect(window.location.pathname).toBe('/second');
    expect(screen.getByText('two views of playground')).toBeTruthy();
    expect(mounts).toHaveBeenCalledTimes(1);
    expect(unmounts).not.toHaveBeenCalled();
    expect(module.load).toHaveBeenCalledTimes(1);
  });

  it('opens a module at a route below the root on a reload there', async () => {
    openAt('/second');
    const module = twoViews();
    render(<App config={config({ dev: true, name: 'playground', modules: ['two-views'] })} modules={[module]} />);

    expect(await screen.findByText('two views of playground')).toBeTruthy();
    expect(window.location.pathname).toBe('/second');
  });

  it('leads an unknown path back to the root', async () => {
    const module = twoViews();
    render(<App config={config({ dev: true, name: 'playground', modules: ['two-views'] })} modules={[module]} />);
    await screen.findByText('two views of playground');

    fireEvent.click(screen.getByRole('link', { name: 'to no view' }));

    expect(window.location.pathname).toBe('/');
    expect(screen.getByText('two views of playground')).toBeTruthy();
  });

  it('shows a notice in place of a module whose code cannot be fetched', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const module: UiModule = {
      ...twoViews(),
      load: vi.fn(async () => { throw new TypeError('Failed to fetch dynamically imported module'); }),
    };
    render(<App config={config({ dev: true, modules: ['two-views'] })} modules={[module]} />);

    expect((await screen.findByRole('alert')).textContent).toContain('This page could not be loaded.');
    expect(screen.getByRole('button', { name: 'Reload' })).toBeTruthy();
  });
});
