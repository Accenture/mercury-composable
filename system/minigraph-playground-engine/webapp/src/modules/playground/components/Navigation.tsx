import { NavLink } from 'react-router';
import { PLAYGROUND_CONFIGS } from '../config/playgrounds';
import { useWebSocketContext } from '../contexts/WebSocketContext';
import { type WsPhase } from '../contexts/WebSocketContext';
import { type ToastType } from '../hooks/useToast';
import NavMenu, { type DotStatus } from './NavMenu/NavMenu';
import SessionMenu from './SessionMenu/SessionMenu';
import { makeWsUrl } from '../utils/urls';
import type { SessionCollaborationController } from '../session/sessionTypes';
import { SERVICE_LINKS } from '../../../kits/serviceLinks';
import styles from './Navigation.module.css';

// ---------
// Helpers
// ---------

/**
 * Derives a single aggregate dot status from an array of per-playground phases.
 * - all connected  → 'connected'
 * - all idle       → 'idle'
 * - any connecting → 'connecting'
 * - mixed          → 'partial'
 */
function aggregateDotStatus(phases: WsPhase[]): DotStatus {
  if (phases.every(p => p === 'connected'))  return 'connected';
  if (phases.every(p => p === 'idle'))       return 'idle';
  if (phases.some(p => p === 'connecting'))  return 'connecting';
  return 'partial';
}

function phaseToDotStatus(phase: WsPhase): DotStatus {
  if (phase === 'connected')  return 'connected';
  if (phase === 'connecting') return 'connecting';
  return 'idle';
}

// ----------
// Component
// ----------

/** A view of another module of the page, as the shell lists it. */
export interface OtherView {
  title: string;
  route: string;
}

interface NavigationProps {
  /** Forwarded from the host Playground's useToast() so connect/disconnect
   *  notifications appear in the same rendered toast stack. */
  addToast: (message: string, type?: ToastType) => void;
  sessionCollaboration?: SessionCollaborationController | null;
  /** When provided, the Tools menu ends with "Graph set packaging", which opens the graph-set panel. */
  onPackageGraphs?: () => void;
  /** Opens the graph-set panel straight in its Deploy view - hot deploy and undeploy (RFC-0017). */
  onDeployGraphs?: () => void;
  /** When provided, the Tools menu offers "Graph schema", which opens the schema panel (RFC-0007). */
  onEditSchema?: () => void;
  /** The views of the page's other modules - the Inbox, where the engine offers it - listed below the playgrounds. */
  otherViews?: readonly OtherView[];
}

export default function Navigation({
  addToast, sessionCollaboration, onPackageGraphs, onDeployGraphs, onEditSchema, otherViews = [],
}: NavigationProps) {
  const ctx = useWebSocketContext();

  // Collect live phases for the aggregate dot on the Tools menu
  const phases = PLAYGROUND_CONFIGS.map(cfg => ctx.getSlot(cfg.wsPath).phase);
  const toolsDotStatus = aggregateDotStatus(phases);

  const allConnected  = phases.every(p => p === 'connected');
  const anyConnecting = phases.some(p => p === 'connecting');

  function handleConnectAll() {
    PLAYGROUND_CONFIGS.forEach(cfg => {
      if (ctx.getSlot(cfg.wsPath).phase === 'idle') {
        ctx.connect(cfg.wsPath, addToast);
      }
    });
  }

  function handleDisconnectAll() {
    PLAYGROUND_CONFIGS.forEach(cfg => {
      const { phase } = ctx.getSlot(cfg.wsPath);
      if (phase === 'connected' || phase === 'connecting') {
        ctx.disconnect(cfg.wsPath);
      }
    });
  }

  return (
    <nav className={styles.nav} aria-label="Main navigation">

      {sessionCollaboration && (
        <SessionMenu controller={sessionCollaboration} />
      )}

      {/* ── Tools (nav + connection status combined) ── */}
      <NavMenu label="Tools" dotStatus={toolsDotStatus}>
        {(close) => (<>
        {/* ── Connect / Disconnect All ── */}
        <div className={styles.connectAllRow}>
          <button
            className={`${styles.connectAllBtn} ${allConnected ? styles.connectAllBtnStop : ''}`}
            onClick={allConnected ? handleDisconnectAll : handleConnectAll}
            disabled={anyConnecting}
            aria-label={anyConnecting ? 'Connecting…' : allConnected ? 'Disconnect all WebSockets' : 'Connect all WebSockets'}
          >
            {anyConnecting ? 'Connecting…' : allConnected ? 'Disconnect All' : 'Connect All'}
          </button>
        </div>

        <ul className={styles.menuList} role="none">
          {PLAYGROUND_CONFIGS.map((cfg) => {
            const { phase } = ctx.getSlot(cfg.wsPath);
            const dotStatus = phaseToDotStatus(phase);
            const isConnected  = phase === 'connected';
            const isConnecting = phase === 'connecting';

            const dotClass =
              dotStatus === 'connected'  ? styles.toolDotConnected  :
              dotStatus === 'connecting' ? styles.toolDotConnecting :
                                          styles.toolDotIdle;

            return (
              <li key={cfg.path} role="none" className={styles.toolRow}>
                {/* Navigate to the playground */}
                <NavLink
                  to={cfg.path}
                  role="menuitem"
                  className={({ isActive }) =>
                    `${styles.toolLink} ${isActive ? styles.toolLinkActive : ''}`
                  }
                >
                  <span className={`${styles.toolDot} ${dotClass}`} aria-hidden="true" />
                  <span className={styles.toolLabel}>{cfg.label}</span>
                </NavLink>

                {/* Connect / disconnect — kept separate from the NavLink so
                    clicking it doesn't also navigate */}
                <button
                  className={`${styles.toolConnectBtn} ${isConnected ? styles.toolConnectBtnStop : ''}`}
                  onClick={() =>
                    isConnected || isConnecting
                      ? ctx.disconnect(cfg.wsPath)
                      : ctx.connect(cfg.wsPath, addToast)
                  }
                  disabled={isConnecting}
                  aria-label={
                    isConnecting ? 'Connecting…' :
                    isConnected  ? `Disconnect ${cfg.label}` :
                                   `Connect ${cfg.label}`
                  }
                  title={isConnecting ? 'Connecting…' : makeWsUrl(cfg.wsPath)}
                >
                  {isConnecting ? '…' : isConnected ? 'Stop' : 'Start'}
                </button>
              </li>
            );
          })}
        </ul>

        {/* ── The views of the page's other modules ── */}
        {otherViews.length > 0 && (
          <ul className={`${styles.menuList} ${styles.menuSection}`} role="none">
            {otherViews.map(view => (
              <li key={view.route} role="none">
                <NavLink to={view.route} role="menuitem" className={styles.menuItem} onClick={close}>
                  {view.title}
                </NavLink>
              </li>
            ))}
          </ul>
        )}

        {/* ── Graph schema (the schema panel, RFC-0007), graph set packaging (ADR-0027) and deployment (RFC-0017) ── */}
        {(onEditSchema || onPackageGraphs || onDeployGraphs) && (
          <ul className={`${styles.menuList} ${styles.menuSection}`} role="none">
            {onEditSchema && (
              <li role="none">
                <button
                  type="button"
                  role="menuitem"
                  className={`${styles.menuItem} ${styles.menuButton}`}
                  onClick={() => { close(); onEditSchema(); }}
                  title="Declare the graph's request and response contract - the schema on the root and end nodes"
                >
                  📐 Graph schema
                </button>
              </li>
            )}
            {onPackageGraphs && (
            <li role="none">
              <button
                type="button"
                role="menuitem"
                className={`${styles.menuItem} ${styles.menuButton}`}
                onClick={() => { close(); onPackageGraphs(); }}
                title="Pack graph models into a graph set (<set>.pack), or inspect one"
              >
                📦 Graph set packaging
              </button>
            </li>
            )}
            {onDeployGraphs && (
            <li role="none">
              <button
                type="button"
                role="menuitem"
                className={`${styles.menuItem} ${styles.menuButton}`}
                onClick={() => { close(); onDeployGraphs(); }}
                title="Deploy a certified graph set to this running engine, or undeploy one - hot deployment, no restart"
              >
                🚀 Graph set deployment
              </button>
            </li>
            )}
          </ul>
        )}
        </>)}
      </NavMenu>

      {/* ── Quick Links ─── */}
      <NavMenu label="Quick Links">
        <ul className={styles.menuList} role="none">
          {SERVICE_LINKS.map(link => (
            <li key={link.href} role="none">
              <a
                href={link.href}
                role="menuitem"
                className={styles.menuItem}
                target="_blank"
                rel="noopener noreferrer"
              >
                {link.label}
                <span className={styles.externalIcon} aria-hidden="true">↗</span>
              </a>
            </li>
          ))}
        </ul>
      </NavMenu>

    </nav>
  );
}
