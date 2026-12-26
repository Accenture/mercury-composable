import { describe, expect, it } from 'vitest';
import { resolvePanelTitle } from '../panelName';

const DEFAULT_TITLE = 'Minigraph Playground';

describe('resolvePanelTitle', () => {
  it('shows the name the engine reported', () => {
    expect(resolvePanelTitle(DEFAULT_TITLE, 'My Awesome Dev Dashboard')).toBe('My Awesome Dev Dashboard');
  });

  it('keeps the default title when the engine reported no name', () => {
    expect(resolvePanelTitle(DEFAULT_TITLE)).toBe(DEFAULT_TITLE);
    expect(resolvePanelTitle(DEFAULT_TITLE, undefined)).toBe(DEFAULT_TITLE);
    expect(resolvePanelTitle(DEFAULT_TITLE, null)).toBe(DEFAULT_TITLE);
    expect(resolvePanelTitle(DEFAULT_TITLE, '')).toBe(DEFAULT_TITLE);
  });

  it('treats a blank name as none and trims the name it shows', () => {
    expect(resolvePanelTitle(DEFAULT_TITLE, '   ')).toBe(DEFAULT_TITLE);
    expect(resolvePanelTitle(DEFAULT_TITLE, '  Ops Dashboard  ')).toBe('Ops Dashboard');
  });

  it('shows the name as text, whatever characters it holds', () => {
    expect(resolvePanelTitle(DEFAULT_TITLE, 'R&D <dev> "blue"')).toBe('R&D <dev> "blue"');
  });
});
