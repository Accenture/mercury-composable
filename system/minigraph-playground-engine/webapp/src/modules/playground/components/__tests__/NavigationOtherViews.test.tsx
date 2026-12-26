// @vitest-environment happy-dom

import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router';
import { PLAYGROUND_CONFIGS } from '../../config/playgrounds';
import Navigation from '../Navigation';

// The connection manager is not what this test is about: every playground is idle.
vi.mock('../../contexts/WebSocketContext', () => ({
  useWebSocketContext: () => ({
    getSlot: () => ({ phase: 'idle' }),
    connect: vi.fn(),
    disconnect: vi.fn(),
  }),
}));

afterEach(cleanup);

/** The playgrounds as the menu lists them: in the order of their configuration. */
const PLAYGROUNDS = PLAYGROUND_CONFIGS.map(config => [config.label, config.path]);

function toolsMenu(otherViews?: Array<{ title: string; route: string }>) {
  render(
    <MemoryRouter>
      <Navigation addToast={() => {}} otherViews={otherViews} />
    </MemoryRouter>,
  );
  fireEvent.click(screen.getByRole('button', { name: /Tools/ }));
}

describe('the Tools menu and the page\'s other modules', () => {
  it('lists the views of the other modules below the playgrounds', () => {
    toolsMenu([{ title: 'Inbox', route: '/inbox' }]);

    const links = screen.getAllByRole('menuitem').filter(item => item.tagName === 'A');
    expect(links.map(link => [link.textContent, link.getAttribute('href')])).toEqual([
      ...PLAYGROUNDS,
      ['Inbox', '/inbox'],
    ]);
  });

  it('lists the playgrounds alone where the page has no other module', () => {
    toolsMenu();

    const links = screen.getAllByRole('menuitem').filter(item => item.tagName === 'A');
    expect(links.map(link => [link.textContent, link.getAttribute('href')])).toEqual(PLAYGROUNDS);
  });

  it('closes when a view of another module is picked', () => {
    toolsMenu([{ title: 'Inbox', route: '/inbox' }]);
    fireEvent.click(screen.getByRole('menuitem', { name: 'Inbox' }));
    expect(screen.queryByRole('menuitem', { name: 'Inbox' })).toBeNull();
  });
});
