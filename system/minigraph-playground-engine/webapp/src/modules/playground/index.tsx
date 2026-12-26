import { useEffect } from 'react';
import { Routes, Route } from 'react-router';
import type { Shell } from '../../shell/api';
import Playground from './components/Playground';
import { PLAYGROUND_CONFIGS } from './config/playgrounds';
import { WebSocketProvider } from './contexts/WebSocketContext';
import { ClipboardProvider } from './contexts/ClipboardContext';

/** The browser tab's title while the Playground is shown. */
export const PLAYGROUND_TAB_TITLE = 'Minigraph Playground';

/**
 * The Playground module: the playgrounds of `config/playgrounds.ts`, one route each.
 *
 * To add a playground tool, edit `config/playgrounds.ts` and add its entry to `module.ts` -
 * the route, the navigation link and the connection dot follow from the config.
 */
export default function PlaygroundModule({ shell }: { shell: Shell }) {
  useEffect(() => {
    document.title = PLAYGROUND_TAB_TITLE;
  }, []);

  return (
    // The connection manager lives in the module, above its routes: the connections survive a
    // move between the two playgrounds, and a page that never shows the module - every page
    // outside development - opens no WebSocket.
    <WebSocketProvider>
      <ClipboardProvider>
        <Routes>
          {PLAYGROUND_CONFIGS.map((cfg) => (
            <Route
              key={cfg.path}
              path={cfg.path}
              element={<Playground key={cfg.path} config={cfg} panelName={shell.config.panelName} />}
            />
          ))}
        </Routes>
      </ClipboardProvider>
    </WebSocketProvider>
  );
}
