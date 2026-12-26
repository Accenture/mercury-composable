import type { UiConfig } from './api';

/** The engine's endpoint that says what the application is. */
export const UI_CONFIG_PATH = '/api/ui/config';

/**
 * What the shell assumes when the engine does not answer the config call: no development mode
 * and no module. The page then shows the home view, which needs nothing from the engine. The
 * mode that the engine reports is a courtesy and not a gate - every development service is
 * absent outside development, whatever the page shows.
 */
export const FALLBACK_CONFIG: UiConfig = { dev: false, name: '', panelName: '', modules: [] };

function text(value: unknown): string {
  return typeof value === 'string' ? value.trim() : '';
}

/**
 * Reads the engine's answer. A field of the wrong type is read as absent, so that an answer
 * from another version of the engine never breaks the page.
 */
export function parseUiConfig(body: unknown): UiConfig {
  if (body === null || typeof body !== 'object' || Array.isArray(body)) {
    return FALLBACK_CONFIG;
  }
  const source = body as Record<string, unknown>;
  const modules = Array.isArray(source.modules)
    ? source.modules.filter((id): id is string => typeof id === 'string' && id.length > 0)
    : [];
  return {
    dev: source.dev === true,
    name: text(source.name),
    panelName: text(source.panel_name),
    modules,
  };
}

/**
 * Asks the engine what it is, once, when the page starts. Any failure - no such endpoint, an
 * error status, a body that is not JSON, no network - gives the fallback.
 */
export async function loadUiConfig(request: typeof fetch = fetch): Promise<UiConfig> {
  try {
    const response = await request(UI_CONFIG_PATH, { headers: { Accept: 'application/json' } });
    if (!response.ok) {
      return FALLBACK_CONFIG;
    }
    return parseUiConfig(await response.json());
  } catch {
    return FALLBACK_CONFIG;
  }
}
