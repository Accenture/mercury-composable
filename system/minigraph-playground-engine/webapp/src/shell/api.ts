/**
 * The shell's interface - the one file of the shell that a module may import.
 *
 * The web application is a shell and modules, built into one bundle (RFC-0024). The shell asks
 * the engine what it is, registers the modules that the engine offers, and loads a module as a
 * chunk of its own when one of its routes is first opened. A module is a folder under
 * `src/modules/`: it imports from this file and from `src/kits/`, never from another module and
 * never from the rest of the shell. `src/shell/__tests__/boundary.test.ts` holds that rule.
 *
 * This interface is the web application's own structure. It is no contract for an application
 * outside this folder, and a later change may alter it.
 */
import type { ComponentType } from 'react';

/** What the engine reports about itself, from `GET /api/ui/config`. */
export interface UiConfig {
  /** true when the engine runs in development mode (`app.env=dev`) */
  dev: boolean;
  /** the application's name; empty when the engine did not answer */
  name: string;
  /** the name a deployment gives the Minigraph panel (`playground.panel.name`); empty for none */
  panelName: string;
  /** the ids of the modules that the application offers */
  modules: string[];
}

/** A view of a module that the navigation lists. */
export interface ModuleEntry {
  /** the name shown for the view */
  title: string;
  /** the view's route: `/`, or a path that starts with `/` and has no trailing slash */
  route: string;
}

/** A view that the page offers, as a module's own navigation may show it. */
export interface ShellEntry extends ModuleEntry {
  /** the id of the module that the view belongs to; `home` for the shell's home view */
  module: string;
}

/** One event of a stream of server-sent events. */
export interface StreamEvent {
  /** the event's name; `message` when the stream names none */
  event: string;
  /** the event's data, as the text that was sent */
  data: string;
  /** the event's id, when the stream gives one */
  id?: string;
}

/** A stream connects, is open, or waits before it connects again. */
export type StreamState = 'connecting' | 'open' | 'waiting';

export interface StreamOptions {
  /** the headers of a connection; read for every connection */
  headers?: () => Record<string, string>;
  /** told at every change of the stream's state */
  onState?: (state: StreamState) => void;
}

/** What a module receives from the shell. */
export interface Shell {
  /** what the engine reported when the page started */
  config: UiConfig;
  /** every view that the page offers: the home view where it is shown, and each registered module's views */
  entries: readonly ShellEntry[];
  /**
   * A call to the server that serves the page. A module makes its calls through it, so that the
   * session's authorization is added in one place once the sign-in is built.
   */
  request: (path: string, init?: RequestInit) => Promise<Response>;
  /**
   * Follows a stream of server-sent events, read with `fetch`, until the function it returns is
   * called. A stream that ends or fails is opened again, after a pause that grows. The path is
   * read for every connection, so a caller that keeps a cursor writes it into the path; a stream
   * whose events carry an id is asked to continue after the last one (`Last-Event-ID`).
   */
  events: (
    path: string | (() => string),
    onEvent: (event: StreamEvent) => void,
    options?: StreamOptions,
  ) => () => void;
}

/** A module, as the registry (`src/modules.ts`) lists it. */
export interface UiModule {
  /** the id that the engine names in `UiConfig.modules` */
  id: string;
  /** `dev`: registered in development mode only; `always`: in every environment */
  availability: 'dev' | 'always';
  /** an optional further condition on what the engine reported */
  offered?: (config: UiConfig) => boolean;
  /** the module's views; the shell mounts the module on each route and below it */
  entries: ModuleEntry[];
  /** loads the module's code; the default export is rendered with the shell */
  load: () => Promise<{ default: ComponentType<{ shell: Shell }> }>;
}
