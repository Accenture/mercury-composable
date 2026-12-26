import { describe, expect, it } from 'vitest';
import { playground } from '../module';
import { PLAYGROUND_CONFIGS } from '../config/playgrounds';

describe('the Playground module', () => {
  it('exists in development mode alone', () => {
    expect(playground.id).toBe('playground');
    expect(playground.availability).toBe('dev');
  });

  it('has one entry for each configured playground, with its route and its label', () => {
    const entries = [...playground.entries].sort((a, b) => a.route.localeCompare(b.route));
    const configured = PLAYGROUND_CONFIGS
      .map(config => ({ title: config.label, route: config.path }))
      .sort((a, b) => a.route.localeCompare(b.route));
    expect(entries).toEqual(configured);
  });
});
