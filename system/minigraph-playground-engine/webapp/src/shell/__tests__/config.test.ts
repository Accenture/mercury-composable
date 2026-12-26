import { describe, expect, it, vi } from 'vitest';
import { FALLBACK_CONFIG, UI_CONFIG_PATH, loadUiConfig, parseUiConfig } from '../config';

function answer(body: unknown, status = 200): typeof fetch {
  return vi.fn(async () => new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })) as unknown as typeof fetch;
}

describe('parseUiConfig', () => {
  it('reads the mode, the names and the modules', () => {
    expect(parseUiConfig({ dev: true, name: 'my-app', panel_name: ' Ops Board ', modules: ['playground'] }))
      .toEqual({ dev: true, name: 'my-app', panelName: 'Ops Board', modules: ['playground'] });
  });

  it('reads development mode from the literal true alone', () => {
    for (const dev of ['true', 1, 'dev', null, undefined]) {
      expect(parseUiConfig({ dev, modules: ['playground'] }).dev).toBe(false);
    }
  });

  it('reads a field of the wrong type as absent', () => {
    expect(parseUiConfig({ dev: false, name: 7, panel_name: null, modules: 'playground' }))
      .toEqual({ dev: false, name: '', panelName: '', modules: [] });
    expect(parseUiConfig({ dev: true, modules: ['playground', 3, '', null, 'inbox'] }).modules)
      .toEqual(['playground', 'inbox']);
  });

  it('gives the fallback for a body that is no object', () => {
    for (const body of [null, undefined, 'dev', 3, ['playground']]) {
      expect(parseUiConfig(body)).toEqual(FALLBACK_CONFIG);
    }
  });
});

describe('loadUiConfig', () => {
  it('asks the engine once, for JSON, at the config path', async () => {
    const request = answer({ dev: true, name: 'my-app', panel_name: '', modules: ['playground'] });
    await expect(loadUiConfig(request)).resolves.toEqual({
      dev: true, name: 'my-app', panelName: '', modules: ['playground'],
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith(UI_CONFIG_PATH, { headers: { Accept: 'application/json' } });
  });

  it('gives the fallback when the application has no such endpoint', async () => {
    await expect(loadUiConfig(answer({ type: 'error', status: 404, message: 'Resource not found' }, 404)))
      .resolves.toEqual(FALLBACK_CONFIG);
  });

  it('gives the fallback for an error status even when its body reads as a config', async () => {
    await expect(loadUiConfig(answer({ dev: true, modules: ['playground'] }, 503)))
      .resolves.toEqual(FALLBACK_CONFIG);
  });

  it('gives the fallback for a body that is not JSON', async () => {
    const request = vi.fn(async () => new Response('<html>', { status: 200 })) as unknown as typeof fetch;
    await expect(loadUiConfig(request)).resolves.toEqual(FALLBACK_CONFIG);
  });

  it('gives the fallback when the request fails', async () => {
    const request = vi.fn(async () => { throw new TypeError('Failed to fetch'); }) as unknown as typeof fetch;
    await expect(loadUiConfig(request)).resolves.toEqual(FALLBACK_CONFIG);
  });

  it('offers nothing and no development mode in the fallback', () => {
    expect(FALLBACK_CONFIG).toEqual({ dev: false, name: '', panelName: '', modules: [] });
  });
});
