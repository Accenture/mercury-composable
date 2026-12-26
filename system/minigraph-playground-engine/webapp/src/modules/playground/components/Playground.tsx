import { useState, useMemo, useCallback, useEffect, useRef } from 'react';
import { useNavigate } from 'react-router';
import { Group, Panel, Separator, type PanelImperativeHandle } from 'react-resizable-panels';
import styles from './Playground.module.css';
import { validatePayload, formatJSON } from '../utils/validators';
import { resolvePanelTitle } from '../utils/panelName';
import { useToast } from '../hooks/useToast';
import { useLocalStorage } from '../hooks/useLocalStorage';
import { useWebSocket } from '../hooks/useWebSocket';
import { useMediaQuery } from '../hooks/useMediaQuery';
import { useGraphData } from '../hooks/useGraphData';
import { useAutoGraphRefresh } from '../hooks/useAutoGraphRefresh';
import { useAutoHelpNavigate } from '../hooks/useAutoHelpNavigate';
import { useSendToJsonPath } from '../hooks/useSendToJsonPath';
import { useMockUploadPanel } from '../hooks/useMockUploadPanel';
import { useLargePayloadDownload } from '../hooks/useLargePayloadDownload';
import { useSavedGraphs } from '../hooks/useSavedGraphs';
import { useGraphSaveName } from '../hooks/useGraphSaveName';
import { useGraphRunWorkflow } from '../hooks/useGraphRunWorkflow';
import { useSavedGraphWorkflow } from '../hooks/useSavedGraphWorkflow';
import { buildClipboardPastePlan } from '../clipboard/paste';
import { buildBatchClipToast } from '../clipboard/batchClipSummary';
import { createGraphAuthoringExecutor } from '../graphActions/graphAuthoringExecutor';
import {
  describeRemovedRelations,
  planConnectionRemoval,
  type ConnectionRemovalRequest,
} from '../graphActions/connectionEdits';
import {
  buildConnectionCreateUndo,
  buildConnectionRemovalUndo,
  buildNodeCreateUndo,
  buildNodeDeleteUndo,
  buildNodeEditUndo,
  type UndoEntry,
} from '../graphActions/undoCommands';
import { useGraphUndo } from '../hooks/useGraphUndo';
import { MAX_BATCH_NODE_ACTIONS } from '../graphActions/batchNodeActions';
import { ToastContainer } from './Toast';
import Navigation, { type OtherView } from './Navigation';
import GraphSaveButton from './GraphSaveButton/GraphSaveButton';
import SavedGraphsMenu from './SavedGraphsMenu/SavedGraphsMenu';
import RightPanel from './RightPanel/RightPanel';
import LeftPanel from './LeftPanel/LeftPanel';
import NodeEditPanel from './NodeEditPanel/NodeEditPanel';
import MockUploadPanel from './MockUploadPanel/MockUploadPanel';
import GraphSetPanel from './GraphSetPanel/GraphSetPanel';
import SchemaPanel from './SchemaPanel/SchemaPanel';
import ConnectionPopover from './ConnectionPopover/ConnectionPopover';
import { useGraphAuthoring } from './GraphAuthoring/useGraphAuthoring';
import { useSessionCollaboration } from '../session/useSessionCollaboration';
import ClipboardSidebar from './ClipboardSidebar/ClipboardSidebar';
import HelpBrowser from './HelpBrowser/HelpBrowser';
import { ClipboardDuplicateDialog } from './ClipboardSidebar/ClipboardDuplicateDialog';
import { GraphDownloadDialog } from './GraphFileDialogs/GraphDownloadDialog';
import { GraphImportConfirmDialog } from './GraphFileDialogs/GraphImportConfirmDialog';
import { useGraphFileImport } from '../hooks/useGraphFileImport';
import { useGraphSetPanel } from '../hooks/useGraphSetPanel';
import { useSchemaPanel } from '../hooks/useSchemaPanel';
import { SCHEMA_NODE_ALIAS, type SchemaSide } from '../utils/graphSchema';
import { buildGraphFileText, graphFileName, saveTextFile, suggestGraphId, supportsSaveFilePicker } from '../utils/graphFile';
import { type PlaygroundConfig } from '../config/playgrounds';
import { resolveBundledHelpTopic } from '../utils/localHelpCommand';
import { useWebSocketContext } from '../contexts/WebSocketContext';
import { useClipboardContext } from '../contexts/ClipboardContext';
import { ProtocolBus } from '../protocol/bus';
import { useProtocolKernel } from '../protocol/useProtocolKernel';
import type { GraphLinkEvent } from '../protocol/events';
import type { NodeActionTextResult } from '../utils/messageParser';
import type { ClipboardItemRecord } from '../clipboard/db';
import type { MinigraphNode, MinigraphConnection } from '../utils/graphTypes';
import type { GraphClipItem } from './GraphView/selectionTargets';

interface PlaygroundProps {
  config: PlaygroundConfig;
  /** the name the engine reported for the Minigraph panel (playground.panel.name), if any */
  panelName?: string;
  /** the views of the page's other modules, which the Tools menu lists below the playgrounds */
  otherViews?: readonly OtherView[];
}

/**
 * What currently occupies the left panel slot. The node editor, the
 * mock-upload form, the graph-set panel and the schema panel take the
 * console's space in turn; the console itself is the resting state.
 */
type LeftPanelMode = 'console' | 'node-edit' | 'upload' | 'package' | 'schema';

/**
 * Default left-panel widths per slot content, as percentages of the
 * playground width. The console opens at one third and leaves two thirds to
 * the graph view and help (Eric, 2026-10-01; it was 40%); the in-place
 * forms are narrow cards that only need 30% (Eric's spec, 2026-09-09).
 * Applied when the playground opens and on every slot-content change; a
 * separator drag holds until the slot content changes or the page reloads.
 */
const LEFT_PANEL_DEFAULT_PERCENT: Record<LeftPanelMode, number> = {
  'console':   100 / 3,
  'node-edit': 30,
  'upload':    30,
  'package':   30,
  // the schema rows carry path, type, required and description side by side
  'schema':    38,
};

/** Default width of the clipboard sidebar, as a percentage of the playground width. */
const CLIPBOARD_DEFAULT_PERCENT = 20;

/**
 * react-resizable-panels reads a bare number as pixels, so a percentage is
 * passed as a string with an explicit unit.
 */
function asPercent(value: number): string {
  return `${value}%`;
}

export default function Playground({ config, panelName, otherViews }: PlaygroundProps) {
  const { title: configTitle, titleFromServer, wsPath, storageKeyPayload, storageKeyHistory, storageKeyTab, storageKeySavedGraphs, supportsUpload, supportsClipboard, supportsHelp, helpContentProfile = 'minigraph', supportsAuthoring, supportsGraphRun, supportsSessionCollaboration, tabs } = config;
  // the server may rename the panel (playground.panel.name); the config title is the default
  const title = useMemo(
    () => (titleFromServer ? resolvePanelTitle(configTitle, panelName) : configTitle),
    [titleFromServer, configTitle, panelName],
  );

  const navigate = useNavigate();

  // Persisted payload (survives navigation / refresh via localStorage).
  const [storedPayload, setStoredPayload] = useLocalStorage<string>(storageKeyPayload, '');
  const ctx = useWebSocketContext();

  // Cross-playground payload transfer: when the user clicks ➡️ in the
  // Minigraph console to send a JSON result to JSON-Path, Playground.tsx
  // calls ctx.setPendingPayload() and navigates.  The receiving playground
  // peeks it here at mount (useState initialiser) and then consumes it
  // reactively via the effect below (if the playground is already mounted).
  // Using a separate useState means we never write cross-playground payloads
  // to localStorage. null = no override; the stored value is used instead.
  const [payloadOverride, setPayloadOverride] = useState<string | null>(() =>
    ctx.peekPendingPayload(wsPath)
  );

  // Reactively consume a pending payload deposited by useLargePayloadDownload.
  // takePendingPayload has a new identity whenever a payload is deposited
  // (backed by useState in the context), so this effect fires precisely when
  // a new payload arrives — covering both the first-mount and already-mounted cases.
  const { takePendingPayload } = ctx;
  useEffect(() => {
    const pending = takePendingPayload(wsPath);
    if (pending !== null) {
      setPayloadOverride(pending);
    }
  }, [takePendingPayload, wsPath]);

  // The active payload: override wins over the persisted value.
  const payload    = payloadOverride ?? storedPayload;
  // Writers: the textarea and format/clear actions always write to localStorage.
  // Clearing the override on any manual edit lets the user take back control.
  const setPayload = useCallback((value: string | ((prev: string) => string)) => {
    setPayloadOverride(null);
    setStoredPayload(value as string);
  }, [setStoredPayload]);

  // Live payload validation — derived synchronously from payload, no extra render cycle needed
  const payloadValidation = useMemo(
    () => payload ? validatePayload(payload) : { valid: true, error: null, type: null },
    [payload]
  );

  // Toast notifications
  const { toasts, addToast, removeToast } = useToast();

  // ── Protocol Kernel ─────────────────────────────────────────────────────
  const busRef = useRef(new ProtocolBus());
  const bus = busRef.current;

  // Bundled help commands are handled locally — no WebSocket round-trip needed.
  // Define before useWebSocket so it is in scope when the options object is evaluated.
  const handleLocalCommand = useCallback((text: string): boolean => {
    return resolveBundledHelpTopic(text, supportsHelp === true, helpContentProfile) !== null;
  }, [supportsHelp, helpContentProfile]);

  // All WebSocket + console logic lives in the hook
  const ws = useWebSocket({ wsPath, storageKeyHistory, payload, addToast, bus, handleLocalCommand });

  const { classificationMap } = useProtocolKernel({
    messages: ws.messages, bus,
  });

  // ── Session collaboration ────────────────────────────────────────────────
  // The Session dropdown is rendered from Navigation, but this hook is created
  // here because Playground owns the Minigraph ProtocolBus and classification
  // map — and because the session id it captures (the `session` round-trip on
  // mount) is what addresses the live graph endpoint below.
  const sessionCollaboration = useSessionCollaboration({
    enabled: supportsSessionCollaboration === true,
    bus,
    classificationMap,
    connected: ws.connected,
    sendRawText: ws.sendRawText,
    addToast,
  });

  // ── Graph state ────────────────────────────────────────────────────────────────────────
  // The graph view reads the LIVE session graph (`GET /api/graph/session/{id}`)
  // — the graph as the backend session holds it right now. The described
  // temp-model links (`/api/graph/model/…`) stay a human-operator console
  // surface (`describe graph` / `export graph`); the UI does not round-trip
  // through the temp file system to render. The session id arrives via the
  // `session` round-trip on mount, so this path starts null and appears async.
  const sessionGraphPath = sessionCollaboration.state.sessionId !== null
    ? `/api/graph/session/${sessionCollaboration.state.sessionId}`
    : null;

  // Fetch + parse graph data, reveal the Graph tab on content — logic lives in the hook.
  const { graphData, setGraphData, rightTab, setRightTab, isRefreshing, refetchGraph } = useGraphData(
    sessionGraphPath,
    addToast,
    tabs[0],
    tabs,
    storageKeyTab,
  );

  // ── Mock-upload panel (left slot) ────────────────────────────────────────
  const {
    uploadPanelPath, successfulUploadPaths,
    handleOpenUploadPanel, handleCloseUploadPanel,
    handleUploadSuccess, handleUploadError, resetSuccessfulPaths,
  } = useMockUploadPanel({ addToast });

  // ── Graph file import / download ─────────────────────────────────────────
  // A `.json` graph model from the user's computer becomes the session draft
  // through `POST /api/graph/import/{sessionId}`; the engine replays it to every
  // member, and the console line "Graph model imported as draft" is what
  // refreshes the view (useAutoGraphRefresh). Download writes `<graph-id>.json`.
  const graphFileImport = useGraphFileImport({
    sessionId: sessionCollaboration.state.sessionId,
    connected: ws.connected,
    hasGraph:  graphData !== null,
    addToast,
  });
  const [downloadDialogOpen, setDownloadDialogOpen] = useState(false);
  const handleOpenDownloadDialog = useCallback(() => {
    if (!graphData) {
      addToast('No graph to download yet.', 'info');
      return;
    }
    setDownloadDialogOpen(true);
  }, [graphData, addToast]);
  const handleConfirmDownload = useCallback(async (graphId: string) => {
    setDownloadDialogOpen(false);
    if (!graphData) return;
    try {
      const outcome = await saveTextFile(buildGraphFileText(graphData, graphId), graphFileName(graphId));
      if (outcome.saved) {
        addToast(`Graph saved as ${outcome.fileName}`, 'success');
      }
    } catch (err) {
      addToast(`Download failed: ${err instanceof Error ? err.message : String(err)}`, 'error');
    }
  }, [graphData, addToast]);

  // ── Auto-refresh on mutation commands ────────────────────────────────────
  // Graph mutations re-fetch the live session graph directly — no
  // `describe graph` round-trip, no temp-model link involved.
  const clearGraph = useCallback(() => setGraphData(null), [setGraphData]);
  useAutoGraphRefresh({
    bus,
    hasGraph:  graphData !== null,
    connected: ws.connected,
    refetchGraph,
    clearGraph,
    addToast,
  });

  // ── Undo (compensating commands) ──────────────────────────────────────────
  // The backend stays a lightweight command executor (minimalist principle):
  // every UI-initiated mutation captures a pre-mutation snapshot and pushes
  // the inverse console commands. Ctrl+Z and per-toast Undo buttons replay
  // them; the graph redraws from the backend confirmations.
  const graphUndo = useGraphUndo({
    bus,
    connected: ws.connected,
    sendRawText: ws.sendRawText,
    addToast,
  });

  // Pre-mutation snapshots, keyed to the in-flight authoring action.
  const preEditNodeRef = useRef<MinigraphNode | null>(null);
  const pendingConnectionUndoRef = useRef<UndoEntry | null>(null);
  const pendingNodeDeleteUndoRef = useRef(new Map<string, UndoEntry | null>());

  const toastWithUndo = useCallback((message: string, undoId: number | null) => {
    if (undoId === null) {
      addToast(message, 'success');
      return;
    }
    addToast(message, 'success', {
      durationMs: 6000,
      action: { label: 'Undo', onClick: () => graphUndo.undoEntry(undoId) },
    });
  }, [addToast, graphUndo.undoEntry]);

  // Push the inverse only once the backend ACCEPTS the mutation.
  const handleAuthoringAccepted = useCallback((result: NodeActionTextResult) => {
    if (result.action === 'edit-node') {
      const previous = preEditNodeRef.current;
      preEditNodeRef.current = null;
      if (previous && previous.alias === result.alias) {
        toastWithUndo(`Updated node ${previous.alias}`, graphUndo.push(buildNodeEditUndo(previous)));
      }
      return;
    }
    if (result.action === 'create-node' && result.alias) {
      toastWithUndo(`Created node ${result.alias}`, graphUndo.push(buildNodeCreateUndo(result.alias)));
      return;
    }
    if (result.action === 'create-connection') {
      const entry = pendingConnectionUndoRef.current;
      pendingConnectionUndoRef.current = null;
      toastWithUndo(
        `Connected ${result.alias ?? ''} → ${result.targetAlias ?? ''}`,
        graphUndo.push(entry),
      );
      return;
    }
    if (result.action === 'delete-node' && result.alias) {
      const entry = pendingNodeDeleteUndoRef.current.get(result.alias) ?? null;
      pendingNodeDeleteUndoRef.current.delete(result.alias);
      toastWithUndo(`Deleted node ${result.alias}`, graphUndo.push(entry));
    }
  }, [graphUndo.push, toastWithUndo]);

  // ── Session-bound graph state invalidation ───────────────────────────────
  // The rendered graph belongs to the backend WebSocket session.  When the
  // connection drops, that session's graph is gone — clear the view on a real
  // connected→disconnected transition.  The guard ensures this does NOT fire
  // on initial mount when the socket is still in 'idle' or 'connecting' phase.
  const wasConnectedRef = useRef(false);

  useEffect(() => {
    if (wasConnectedRef.current && !ws.connected) {
      setGraphData(null);
    }
    wasConnectedRef.current = ws.connected;
  }, [ws.connected, setGraphData]);

  // ── Help panel state ────────────────────────────────────────────────────
  // Persisted last-viewed help topic (empty string = root index).
  const [activeHelpTopic, setActiveHelpTopic] = useLocalStorage<string>(
    config.storageKeyHelpTopic ?? 'help-topic-fallback',
    ''
  );
  const [helpOpen, setHelpOpen] = useLocalStorage<boolean>('help-panel-open', false);

  // ── Help-hint popover (shows on every app load) ─────────────────────────
  const [helpHintVisible, setHelpHintVisible] = useState(
    () => !!supportsHelp && !helpOpen
  );
  const [helpHintFading, setHelpHintFading] = useState(false);
  const helpHintTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const dismissHelpHint = useCallback(() => {
    if (!helpHintVisible) return;
    setHelpHintFading(true);
    // Remove from DOM after the CSS fade transition completes.
    helpHintTimerRef.current = setTimeout(() => setHelpHintVisible(false), 400);
  }, [helpHintVisible]);

  // Auto-dismiss after 3 seconds.
  useEffect(() => {
    if (!helpHintVisible || helpHintFading) return;
    const id = setTimeout(dismissHelpHint, 3000);
    return () => clearTimeout(id);
  }, [helpHintVisible, helpHintFading, dismissHelpHint]);

  // Dismiss immediately when the help panel opens during the hint window.
  useEffect(() => {
    if (helpOpen && helpHintVisible) dismissHelpHint();
  }, [helpOpen, helpHintVisible, dismissHelpHint]);

  // Cleanup on unmount.
  useEffect(() => {
    return () => { if (helpHintTimerRef.current) clearTimeout(helpHintTimerRef.current); };
  }, []);

  // Ctrl+` toggles the help panel (only for playgrounds that support it).
  useEffect(() => {
    if (!supportsHelp) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.ctrlKey && e.key === '`') {
        e.preventDefault();
        setHelpOpen((prev: boolean) => !prev);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [supportsHelp, setHelpOpen]);

  useAutoHelpNavigate({
    bus,
    setHelpTopic: setActiveHelpTopic,
    onTabSwitch:  supportsHelp ? () => setHelpOpen(true) : () => {},
    enabled: supportsHelp === true,
    contentProfile: helpContentProfile,
  });

  // ── Auto-download large payloads ──────────────────────────────────────────
  // When the server responds with a "Large payload (N) -> GET /api/inspect/…"
  // message (i.e. a namespace value that exceeds the 64 KB inline limit),
  // this hook fetches the data from the provided endpoint and appends the
  // result inline to the console as a collapsible JSON row — no extra user
  // interaction required.
  useLargePayloadDownload({
    bus,
    connected:     ws.connected,
    appendMessage: ws.appendMessage,
    addToast,
  });

  // ── Console panel visibility ─────────────────────────────────────────────
  // Hiding the console gives the right panel the full width, so the graph
  // view can use the whole screen. Persisted like the other panel toggles.
  const [consoleOpen, setConsoleOpen] = useLocalStorage<boolean>('console-panel-open', true);

  // ── Clipboard integration ────────────────────────────────────────────────
  const clipboardCtx = useClipboardContext();

  const [clipboardOpen, setClipboardOpen] = useLocalStorage<boolean>('clipboard-sidebar-open', false);

  const [duplicateDialogState, setDuplicateDialogState] = useState<{
    pendingItem: ClipboardItemRecord;
    existingItem: ClipboardItemRecord;
  } | null>(null);

  const handlePasteToInput = useCallback((item: ClipboardItemRecord) => {
    let plan;
    try {
      plan = buildClipboardPastePlan(item, graphData);
    } catch (err) {
      addToast(`Paste failed: ${err instanceof Error ? err.message : String(err)}`, 'error');
      return;
    }
    ws.setCommand(plan.command);
    addToast(`${plan.verb === 'create' ? 'Create' : 'Update'} command for "${item.node.alias}" pasted to input`, 'info');
  }, [graphData, ws.setCommand, addToast]);

  const handleClipboardDrop = useCallback((itemId: string) => {
    const item = clipboardCtx.items.find(entry => entry.id === itemId);
    if (!item) {
      addToast('Clipboard item is no longer available. It may have been removed in another tab.', 'error');
      return;
    }

    let plan;
    try {
      plan = buildClipboardPastePlan(item, graphData);
    } catch (err) {
      addToast(`Paste failed: ${err instanceof Error ? err.message : String(err)}`, 'error');
      return;
    }
    if (!ws.sendRawText(plan.command)) {
      addToast('Could not send clipboard paste command because the WebSocket is not open.', 'error');
      return;
    }

    addToast(`Clipboard node "${item.node.alias}" sent as ${plan.verb}. Waiting for backend response.`, 'info');
  }, [clipboardCtx.items, graphData, ws.sendRawText, addToast]);

  const handleClipNode = useCallback(async (
    node: MinigraphNode,
    connections: MinigraphConnection[],
  ) => {
    try {
      const result = await clipboardCtx.clipNode(node, connections, {
        sourceWsPath: wsPath,
        sourceLabel: config.label,
      });

      switch (result.status) {
        case 'added':
          addToast(`Node "${node.alias}" clipped to workspace`, 'success');
          break;
        case 'duplicate':
          setDuplicateDialogState({
            pendingItem: result.pendingItem,
            existingItem: result.existingItem,
          });
          break;
        case 'error':
          addToast(`Clip failed: ${result.message}`, 'error');
          break;
      }
    } catch (err) {
      addToast(`Clip failed: ${err instanceof Error ? err.message : String(err)}`, 'error');
    }
  }, [clipboardCtx, wsPath, config.label, addToast]);

  const handleClipNodes = useCallback(async (items: GraphClipItem[]) => {
    if (items.length === 0) {
      addToast('No selected nodes are available to clip.', 'info');
      return;
    }
    if (items.length > MAX_BATCH_NODE_ACTIONS) {
      addToast('Select 100 or fewer nodes to clip at once.', 'error');
      return;
    }

    const summary = { added: 0, duplicates: 0, failed: 0 };
    for (const item of items) {
      if (!item.node?.alias?.trim()) {
        summary.failed += 1;
        continue;
      }
      try {
        const result = await clipboardCtx.clipNode(item.node, item.connections, {
          sourceWsPath: wsPath,
          sourceLabel: config.label,
        });
        if (result.status === 'added') summary.added += 1;
        if (result.status === 'duplicate') summary.duplicates += 1;
        if (result.status === 'error') summary.failed += 1;
      } catch {
        summary.failed += 1;
      }
    }

    const toast = buildBatchClipToast(summary);
    addToast(toast.message, toast.type);
  }, [addToast, clipboardCtx, config.label, wsPath]);

  // ── Saved graphs (localStorage snapshots) ────────────────────────────────
  // Only instantiated when the playground config provides a storage key so
  // playgrounds that don't use this feature have zero overhead.
  const savedGraphs = useSavedGraphs(storageKeySavedGraphs ?? '');

  // ── Save-form default name ────────────────────────────────────────────────
  // Tracks the pre-fill name for the GraphSaveButton input with priority:
  //   1. last-saved name (if this working graph was previously saved)
  //   2. imported name   (if the graph was loaded via `import graph from …`)
  //   3. untitled-{n}    (monotonically incrementing per-playground fallback)
  //
  // The untitled counter key is derived from the saved-graphs key so it stays
  // isolated per playground (e.g. "minigraph-saved-graphs" →
  // "minigraph-untitled-counter").  When there is no saved-graphs key the hook
  // is still instantiated but is effectively unused (the save button is hidden).
  const { defaultName: graphSaveName, savedName: graphSavedName, resetName: resetSaveName } = useGraphSaveName(
    storageKeySavedGraphs ? `${storageKeySavedGraphs}-untitled-counter` : 'untitled-counter',
    bus,
    ws.connected,
    ws.connectionEpoch,
  );

  // ── Resolved graph display name ────────────────────────────────────────────
  // Priority: root node's "name" property (from graph data) → defaultName from
  // the save-name hook (lastSavedName → importedName → untitled-{n}).
  const reliableGraphName = useMemo(() => {
    const rootNode = graphData?.nodes.find(n => n.types.includes('Root'));
    const rootName = typeof rootNode?.properties?.name === 'string' ? rootNode.properties.name : undefined;
    return rootName?.trim() ? rootName : null;
  }, [graphData]);

  const graphDisplayName = reliableGraphName ?? graphSaveName;

  // ── Graph-set panel (left slot) ──────────────────────────────────────────
  // "Graph set packaging" in the Tools menu: graph files and the current graph
  // become one `<set>.pack`, packed on the engine (POST /api/graph-set/pack,
  // where the deployment gate runs); a dropped `.pack` is read back
  // (POST /api/graph-set/unpack) and each of its graphs can become the draft
  // through the file-import path above. The entries survive a close.
  const graphSet = useGraphSetPanel({
    addToast,
    importFiles: graphFileImport.importFiles,
    graphData,
    graphName: graphDisplayName,
  });

  // ── Schema panel (left slot) ─────────────────────────────────────────────
  // "Graph schema" in the Tools menu, or the root/end node editor: the graph
  // contract of RFC-0007 as rows, pre-filled from the engine's contract view
  // of the draft (GET /api/openapi/session/{id}?view=contract), typed from
  // the instance's last run (/api/inspect/{id}/…), and saved through the
  // existing `update node` command so every member sees it. Unsaved rows
  // survive a close.
  const schemaPanel = useSchemaPanel({
    addToast,
    sessionId: sessionCollaboration.state.sessionId,
    connected: ws.connected,
    graphData,
    graphName: graphDisplayName,
    bus,
    sendRawText: ws.sendRawText,
  });

  // ── Graph authoring ───────────────────────────────────────────────────────
  const graphAuthoringExecutor = useMemo(
    () => createGraphAuthoringExecutor(ws.sendRawText),
    [ws.sendRawText],
  );

  const graphAuthoring = useGraphAuthoring({
    bus,
    connected: ws.connected,
    graphData,
    executor: graphAuthoringExecutor,
    onAccepted: handleAuthoringAccepted,
    onUserMessage: addToast,
  });

  // ── In-place node authoring panel ─────────────────────────────────────────
  // An open create-node or edit-node session takes over the left panel slot
  // (the console's space) with the magnified-node editor — the console hides
  // while authoring. consoleOpen itself is never touched, so Esc / Cancel / a
  // successful submit simply unmounts the editor and the slot returns to its
  // previous state (console back if it was open, full-width graph if hidden).
  const authoringState = graphAuthoring.state;
  const nodeEditSession =
    supportsAuthoring && authoringState.status === 'open' &&
    (authoringState.action === 'edit-node' || authoringState.action === 'create-node')
      ? authoringState
      : null;

  // ── Inline connection popover ─────────────────────────────────────────────
  // A create-connection session renders as a popover anchored at the connect
  // gesture's drop point (captured by GraphView), not as a modal.
  const connectionSession =
    supportsAuthoring && authoringState.status === 'open' && authoringState.action === 'create-connection'
      ? authoringState
      : null;
  const [connectionAnchor, setConnectionAnchor] = useState<{ x: number; y: number } | null>(null);

  // Ctrl/Cmd+Z undoes the newest tracked mutation — but never while typing
  // (native text undo) or while an authoring session is open.
  const authoringSessionOpen = nodeEditSession !== null || connectionSession !== null;
  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'z' && event.key !== 'Z') return;
      if (!(event.metaKey || event.ctrlKey) || event.shiftKey || event.altKey) return;
      const target = event.target;
      if (target instanceof Element && target.closest('input, textarea, select, [contenteditable="true"]')) return;
      if (authoringSessionOpen) return;
      if (!graphUndo.hasEntries()) return;
      event.preventDefault();
      graphUndo.undoLast();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [authoringSessionOpen, graphUndo.hasEntries, graphUndo.undoLast]);
  const handleOpenCreateConnection = useCallback(
    (sourceAlias: string, targetAlias: string, anchor?: { x: number; y: number }) => {
      setConnectionAnchor(anchor ?? null);
      // Snapshot the pair's pre-create relations: the inverse must delete the
      // pair and re-add exactly these.
      pendingConnectionUndoRef.current = graphData
        ? buildConnectionCreateUndo(graphData, sourceAlias, targetAlias)
        : null;
      graphAuthoring.openCreateConnection(sourceAlias, targetAlias);
    },
    [graphAuthoring.openCreateConnection, graphData],
  );

  // Connection removal (keyboard Delete on selected edges, or a relation item
  // from the edge context menu): the planner turns the requested DIRECTED
  // removals into backend commands — the pair-wiping `delete connection` plus
  // reconnects for every survivor — sent paced, and the graph redraws from the
  // backend confirmations via the auto-refresh. The removed relations become
  // the undo recipe.
  const handleDeleteConnections = useCallback((requests: ConnectionRemovalRequest[]) => {
    if (!graphData) return;
    const plan = planConnectionRemoval(graphData, requests);
    if (!plan) return; // stale gesture — nothing matches the current graph
    graphUndo.runCommands(plan.commands);
    toastWithUndo(
      `Deleted ${describeRemovedRelations(plan.removed)}`,
      graphUndo.push(buildConnectionRemovalUndo(plan.removed)),
    );
  }, [graphData, graphUndo.push, graphUndo.runCommands, toastWithUndo]);

  // Wraps that capture pre-mutation snapshots before delegating to the
  // authoring hook; the matching undo entry is pushed in onAccepted.
  const handleOpenEditNode = useCallback((node: MinigraphNode) => {
    preEditNodeRef.current = node;
    graphAuthoring.openEditNode(node);
  }, [graphAuthoring.openEditNode]);

  const handleDeleteNode = useCallback((node: MinigraphNode) => {
    pendingNodeDeleteUndoRef.current.set(
      node.alias,
      graphData ? buildNodeDeleteUndo(graphData, node) : null,
    );
    graphAuthoring.deleteNode(node);
  }, [graphAuthoring.deleteNode, graphData]);

  // Restore the scroll position when the console re-mounts (console toggle or
  // an in-place panel closing): the message-driven auto-scroll in useWebSocket
  // only fires on new messages, so an unchanged backlog would otherwise
  // reappear scrolled to the top.
  const consoleRef = ws.consoleRef;
  const consoleVisible = consoleOpen && nodeEditSession === null && uploadPanelPath === null && !graphSet.isOpen && !schemaPanel.isOpen;
  useEffect(() => {
    if (consoleVisible && consoleRef.current) {
      consoleRef.current.scrollTop = consoleRef.current.scrollHeight;
    }
  }, [consoleVisible, consoleRef]);

  // ── Graph run workflow ───────────────────────────────────────────────────
  // The backend graph instance is authoritative. This hook only mirrors
  // acknowledged lifecycle state and serializes the existing text commands.
  const graphRun = useGraphRunWorkflow({
    enabled: supportsGraphRun === true,
    bus,
    connected: ws.connected,
    connectionEpoch: ws.connectionEpoch,
    graphData,
    // Session swap = a different live graph. Mutations within a session
    // already invalidate via the workflow's own graph.mutation subscription,
    // and reconnects via connectionEpoch.
    graphIdentity: sessionGraphPath,
    // Not a gate: a subscribed session runs the graph as an equal partner.
    // Subscribing or unsubscribing resets the workflow.
    isPrimary: sessionCollaboration.isPrimary,
    sendRawText: ws.sendRawText,
    addToast,
  });

  // ── Saved graph workflow ──────────────────────────────────────────────────
  const { handleSaveGraph, handleLoadGraph } = useSavedGraphWorkflow({
    bus,
    connected:    ws.connected,
    sendRawText:  ws.sendRawText,
    saveGraph:    storageKeySavedGraphs ? savedGraphs.saveGraph : null,
    addToast,
  });

  // When a console graph-link row is clicked, show the current graph.
  // The link itself stays a human-facing URL (open it for the raw snapshot);
  // the view renders from the live session endpoint.
  const handleGraphLinkMessage = useCallback((msg: { id: number; raw: string }) => {
    const events = classificationMap.get(msg.id);
    const graphLink = events?.find(e => e.kind === 'graph.link') as GraphLinkEvent | undefined;
    if (graphLink) {
      refetchGraph();
      setRightTab('graph');
    }
  }, [classificationMap, refetchGraph, setRightTab]);

  // ── Cross-playground send to JSON-Path ──────────────────────────────────
  const { handleSendToJsonPath } = useSendToJsonPath({
    ctx, navigate, addToast, wsPath,
  });

  // Responsive layout: stack panels vertically on narrow viewports
  const isMobile = useMediaQuery('(max-width: 768px)');

  // The panel split is deliberately NOT persisted across page loads: the
  // playground always opens at its default widths. A drag saved in
  // localStorage used to win at the next load, so a split dragged in an
  // earlier session looked like a wrong default (reported 2026-09-09 and
  // 2026-10-01). A drag still holds while the user works, until the slot
  // content changes.

  // ── Left panel slot mode + default widths ─────────────────────────────────
  // Priority: the node editor wins the slot, then the upload form, then the
  // graph-set panel, then the schema panel, then the console. Each content
  // type opens at its own default width (console one third, the in-place
  // cards 30%, the schema rows 38%); a manual separator drag holds until the
  // slot content changes again. The two Tools panels never coexist: opening
  // one closes the other.
  const leftPanelMode: LeftPanelMode | null =
    nodeEditSession !== null ? 'node-edit'
    : uploadPanelPath !== null ? 'upload'
    : graphSet.isOpen ? 'package'
    : schemaPanel.isOpen ? 'schema'
    : consoleOpen ? 'console' : null;

  const leftPanelRef = useRef<PanelImperativeHandle | null>(null);
  const previousLeftModeRef = useRef(leftPanelMode);
  useEffect(() => {
    const previous = previousLeftModeRef.current;
    previousLeftModeRef.current = leftPanelMode;
    if (leftPanelMode === null || leftPanelMode === previous) return;
    // Defer one frame: on a closed→open transition the Panel mounts in this
    // commit and its imperative handle is populated after the mount pass.
    const frame = requestAnimationFrame(() => {
      leftPanelRef.current?.resize(asPercent(LEFT_PANEL_DEFAULT_PERCENT[leftPanelMode]));
    });
    return () => cancelAnimationFrame(frame);
  }, [leftPanelMode]);

  // The clipboard sidebar only occupies layout space where it is supported
  // (its open flag is shared in localStorage across playgrounds).
  const clipboardVisible = Boolean(supportsClipboard) && clipboardOpen;

  // The right panel's default is the complement of the left slot's and the
  // clipboard sidebar's, so the defaults always add up to the full width
  // (two thirds beside the console). Help splits vertically inside the right
  // panel, so it does not affect this horizontal default.
  const leftPanelDefaultPercent = leftPanelMode !== null ? LEFT_PANEL_DEFAULT_PERCENT[leftPanelMode] : 0;
  const rightPanelDefaultSize = asPercent(
    100 - leftPanelDefaultPercent - (clipboardVisible ? CLIPBOARD_DEFAULT_PERCENT : 0),
  );

  const handleFormatPayload = useCallback(() => setPayload(formatJSON(payload)), [payload]);

  const handleClearMessages = useCallback(() => {
    ws.clearMessages();
    setGraphData(null);
    // Reset mock-upload session state so ✅ badges clear with the console.
    // The upload panel path is NOT reset here — if the panel is open while the
    // user clears the console, it remains open for the current upload attempt.
    resetSuccessfulPaths();
    // Advance the untitled counter so the next saved graph gets a fresh name.
    resetSaveName();
  }, [ws.clearMessages, setGraphData, resetSuccessfulPaths, resetSaveName]);

  // The toolbar's Upload step opens the mock-input form for THIS session only:
  // the path is this session's own mock endpoint and no console command is
  // sent, so the other members of a collaborative session see nothing until
  // the engine confirms the upload in every member's console.
  const handleOpenMockUpload = useCallback(() => {
    const sessionId = sessionCollaboration.state.sessionId;
    if (sessionId === null) {
      addToast('Could not open the upload form because the session id is not known yet.', 'error');
      return;
    }
    handleOpenUploadPanel(`/api/mock/${sessionId}`);
  }, [sessionCollaboration.state.sessionId, handleOpenUploadPanel, addToast]);

  // The Tools menu's "Graph set packaging" opens the graph-set panel in the
  // console's slot. The node editor keeps the slot while it is open (its
  // edits are not discarded on the user's behalf); an open upload form is
  // closed, as the Console button closes it.
  const handleOpenPackagePanel = useCallback(() => {
    if (nodeEditSession !== null) {
      addToast('Close the node editor first.', 'info');
      return;
    }
    if (uploadPanelPath !== null) {
      handleCloseUploadPanel();
    }
    if (schemaPanel.isOpen) {
      schemaPanel.close();
    }
    graphSet.open();
  }, [nodeEditSession, uploadPanelPath, handleCloseUploadPanel, graphSet.open, schemaPanel, addToast]);

  // The Tools menu's "Graph set deployment": the same panel, opened straight in its Deploy view (RFC-0017).
  const handleOpenDeployPanel = useCallback(() => {
    if (nodeEditSession !== null) {
      addToast('Close the node editor first.', 'info');
      return;
    }
    if (uploadPanelPath !== null) {
      handleCloseUploadPanel();
    }
    if (schemaPanel.isOpen) {
      schemaPanel.close();
    }
    graphSet.openInDeploy();
  }, [nodeEditSession, uploadPanelPath, handleCloseUploadPanel, graphSet.openInDeploy, schemaPanel, addToast]);

  // The Tools menu's "Graph schema" opens the schema panel in the console's
  // slot on the Input tab; the root or end node editor opens it on its own
  // side and closes itself first (the user chose the panel over the editor).
  // An open upload form or graph-set panel is closed, as the Console button
  // closes them.
  const handleOpenSchemaPanel = useCallback((side: SchemaSide = 'input', fromEditor = false) => {
    if (nodeEditSession !== null) {
      if (!fromEditor) {
        addToast('Close the node editor first.', 'info');
        return;
      }
      if (nodeEditSession.phase === 'sending') return;
      graphAuthoring.close();
    }
    if (uploadPanelPath !== null) {
      handleCloseUploadPanel();
    }
    if (graphSet.isOpen) {
      if (graphSet.busy) {
        addToast('Wait for the graph set to finish packing.', 'info');
        return;
      }
      graphSet.close();
    }
    schemaPanel.open(side);
  }, [nodeEditSession, graphAuthoring, uploadPanelPath, handleCloseUploadPanel, graphSet, schemaPanel, addToast]);
  const handleOpenSchemaPanelFromMenu = useCallback(() => handleOpenSchemaPanel('input'), [handleOpenSchemaPanel]);

  // The root and end node editors offer the panel for their own side.
  const nodeEditSchemaSide: SchemaSide | null =
    nodeEditSession !== null && nodeEditSession.action === 'edit-node'
      ? (Object.keys(SCHEMA_NODE_ALIAS) as SchemaSide[]).find(side => SCHEMA_NODE_ALIAS[side] === nodeEditSession.formState.alias.trim()) ?? null
      : null;

  return (
    <div className={styles.wrapper}>
      <ToastContainer toasts={toasts} onRemove={removeToast} />

      {downloadDialogOpen && graphData && (
        <GraphDownloadDialog
          defaultGraphId={suggestGraphId(graphDisplayName)}
          supportsFolderPicker={supportsSaveFilePicker()}
          onConfirm={handleConfirmDownload}
          onCancel={() => setDownloadDialogOpen(false)}
        />
      )}
      {graphFileImport.pending && (
        <GraphImportConfirmDialog
          pending={graphFileImport.pending}
          onReplace={graphFileImport.confirmPending}
          onCancel={graphFileImport.cancelPending}
        />
      )}

      {connectionSession !== null && (
        <ConnectionPopover
          formState={connectionSession.formState}
          phase={connectionSession.phase}
          lockReason={
            connectionSession.phase === 'sending'
              ? 'sending'
              : connectionSession.connectionLost
                ? 'disconnected'
                : null
          }
          serverMessage={connectionSession.serverMessage}
          validationErrors={graphAuthoring.validationErrors}
          anchor={connectionAnchor}
          onFormStateChange={graphAuthoring.updateFormState}
          onSubmit={graphAuthoring.submit}
          onClose={graphAuthoring.close}
        />
      )}

      <header className={styles.header}>
        <h1 className={styles.title}>{title}</h1>
        <div className={styles.headerActions}>
          {storageKeySavedGraphs && (
            <GraphSaveButton
              disabled={!graphData}
              defaultName={graphSaveName}
              savedName={graphSavedName}
              onSave={handleSaveGraph}
              nameExists={savedGraphs.hasGraph}
              connected={ws.connected}
            />
          )}
          {storageKeySavedGraphs && savedGraphs.savedGraphs.length > 0 && (
            <SavedGraphsMenu
              savedGraphs={savedGraphs.savedGraphs}
              onLoad={handleLoadGraph}
              onDelete={savedGraphs.deleteGraph}
              connected={ws.connected}
            />
          )}
          <button
            className={styles.panelToggle}
            onClick={() => {
              // While an in-place panel occupies the console's slot, this
              // button means "give me the console back": close the panel
              // (same discard semantics as Esc/Cancel) and show the console.
              // A submit in flight blocks closing, exactly like Esc/Cancel.
              if (nodeEditSession !== null) {
                if (nodeEditSession.phase !== 'sending') {
                  graphAuthoring.close();
                  setConsoleOpen(true);
                }
                return;
              }
              if (uploadPanelPath !== null) {
                handleCloseUploadPanel();
                setConsoleOpen(true);
                return;
              }
              if (graphSet.isOpen) {
                if (!graphSet.busy) {
                  graphSet.close();
                  setConsoleOpen(true);
                }
                return;
              }
              if (schemaPanel.isOpen) {
                if (!schemaPanel.busy) {
                  schemaPanel.close();
                  setConsoleOpen(true);
                }
                return;
              }
              setConsoleOpen(prev => !prev);
            }}
            aria-label={nodeEditSession !== null
              ? 'Show console panel and close the node editor'
              : uploadPanelPath !== null
                ? 'Show console panel and close the upload form'
                : graphSet.isOpen
                  ? 'Show console panel and close the graph-set panel'
                  : schemaPanel.isOpen
                    ? 'Show console panel and close the schema panel'
                    : consoleOpen ? 'Hide console panel' : 'Show console panel'}
            aria-pressed={consoleVisible}
            title={nodeEditSession !== null
              ? 'Closes the node editor'
              : uploadPanelPath !== null ? 'Closes the upload form'
              : graphSet.isOpen ? 'Closes the graph-set panel'
              : schemaPanel.isOpen ? 'Closes the schema panel' : undefined}
          >
            Console
          </button>
          {supportsClipboard && (
            <button
              className={styles.panelToggle}
              onClick={() => setClipboardOpen(prev => !prev)}
              aria-label={clipboardOpen ? 'Close workspace sidebar' : 'Open workspace sidebar'}
              aria-pressed={clipboardOpen}
            >
              Workspace{clipboardCtx.items.length > 0 ? ` (${clipboardCtx.items.length})` : ''}
            </button>
          )}
          <Navigation
            addToast={addToast}
            sessionCollaboration={supportsSessionCollaboration ? sessionCollaboration : null}
            onPackageGraphs={supportsAuthoring ? handleOpenPackagePanel : undefined}
            onDeployGraphs={supportsAuthoring ? handleOpenDeployPanel : undefined}
            onEditSchema={supportsAuthoring ? handleOpenSchemaPanelFromMenu : undefined}
            otherViews={otherViews}
          />
          {supportsHelp && (
            <div className={styles.helpButtonWrapper}>
              <button
                className={`${styles.helpToggle}${helpHintVisible && !helpHintFading ? ` ${styles.helpTogglePulsing}` : ''}`}
                onClick={() => setHelpOpen(prev => !prev)}
                aria-label={helpOpen ? 'Close help panel' : 'Open help panel'}
                aria-pressed={helpOpen}
              >
                ?
              </button>
              {helpHintVisible && (
                <div
                  className={`${styles.helpHint}${helpHintFading ? ` ${styles.helpHintFading}` : ''}`}
                  onClick={dismissHelpHint}
                  role="status"
                >
                  <kbd className={styles.helpHintKbd}>Ctrl + `</kbd> to toggle help
                </div>
              )}
            </div>
          )}
        </div>
      </header>

      {duplicateDialogState && (
        <ClipboardDuplicateDialog
          existingItem={duplicateDialogState.existingItem}
          pendingItem={duplicateDialogState.pendingItem}
          onReplace={async () => {
            try {
              await clipboardCtx.confirmReplace(
                duplicateDialogState.pendingItem,
                duplicateDialogState.existingItem.id,
              );
              setDuplicateDialogState(null);
              addToast(`Clipboard item "${duplicateDialogState.pendingItem.node.alias}" replaced`, 'success');
            } catch (err) {
              addToast(`Replace failed: ${err instanceof Error ? err.message : String(err)}`, 'error');
            }
          }}
          onCancel={() => {
            setDuplicateDialogState(null);
            addToast('Clip cancelled', 'info');
          }}
        />
      )}

      <Group
        className={styles.panelGroup}
        orientation={isMobile ? 'vertical' : 'horizontal'}
      >
        {leftPanelMode !== null && (
          <>
            <Panel
              panelRef={leftPanelRef}
              defaultSize={asPercent(LEFT_PANEL_DEFAULT_PERCENT[leftPanelMode])}
              minSize="25%"
            >
              {nodeEditSession !== null ? (
                <NodeEditPanel
                  mode={nodeEditSession.action === 'edit-node' ? 'edit' : 'create'}
                  formState={nodeEditSession.formState}
                  phase={nodeEditSession.phase}
                  lockReason={
                    nodeEditSession.phase === 'sending'
                      ? 'sending'
                      : nodeEditSession.connectionLost
                        ? 'disconnected'
                        : null
                  }
                  serverMessage={nodeEditSession.serverMessage}
                  validationErrors={graphAuthoring.validationErrors}
                  onFormStateChange={graphAuthoring.updateFormState}
                  onSubmit={graphAuthoring.submit}
                  onClose={graphAuthoring.close}
                  onOpenSchemaPanel={nodeEditSchemaSide !== null
                    ? () => handleOpenSchemaPanel(nodeEditSchemaSide, true)
                    : undefined}
                />
              ) : uploadPanelPath !== null ? (
                <MockUploadPanel
                  key={uploadPanelPath}
                  uploadPath={uploadPanelPath}
                  onSuccess={handleUploadSuccess}
                  onClose={handleCloseUploadPanel}
                  onError={handleUploadError}
                  description="The JSON becomes the instance's input.body, the optional headers its input.header and the optional model variables its model.{name}. In a shared session every member's instance receives them."
                  inputPathHints={graphRun.inputBodyPaths}
                  inputHeaderHints={graphRun.inputHeaderNames}
                />
              ) : graphSet.isOpen ? (
                <GraphSetPanel
                  controller={graphSet}
                  supportsFolderPicker={supportsSaveFilePicker()}
                />
              ) : schemaPanel.isOpen ? (
                <SchemaPanel
                  controller={schemaPanel}
                  graphName={graphDisplayName}
                  supportsFolderPicker={supportsSaveFilePicker()}
                />
              ) : (
                <LeftPanel
                  messages={ws.messages}
                  classificationMap={classificationMap}
                  onCopy={ws.copyMessages}
                  onClear={handleClearMessages}
                  consoleRef={ws.consoleRef}
                  command={ws.command}
                  onCommandChange={ws.setCommand}
                  onCommandKeyDown={ws.handleKeyDown}
                  onSend={ws.sendCommand}
                  sendDisabled={!ws.connected || !ws.command.trim()}
                  inputDisabled={!ws.connected}
                  commandHistory={ws.history}
                  onGraphLinkMessage={handleGraphLinkMessage}
                  onCopyMessage={() => addToast('Copied to clipboard', 'success')}
                  onSendToJsonPath={handleSendToJsonPath}
                  onUploadMockData={handleOpenUploadPanel}
                  successfulUploadPaths={successfulUploadPaths}
                />
              )}
            </Panel>
            <Separator className={styles.resizeHandle} aria-label="Resize panels" />
          </>
        )}
        <Panel defaultSize={rightPanelDefaultSize} minSize="20%">
          <RightPanel
            tabs={tabs}
            payload={payload}
            onChange={setPayload}
            validation={payloadValidation}
            onFormat={handleFormatPayload}
            onUpload={supportsUpload ? ws.uploadPayload : undefined}
            graphData={graphData}
            graphName={graphDisplayName}
            activeTab={rightTab}
            onTabChange={setRightTab}
            onGraphRenderError={(msg) => addToast(msg, 'error')}
            onGraphDataCopySuccess={() => addToast('Graph JSON copied to clipboard!', 'success')}
            onGraphDataCopyError={() => addToast('Copy failed', 'error')}
            graphRunControls={supportsGraphRun ? {
              phase: graphRun.phase,
              canInstantiate: graphRun.canInstantiate,
              canUpload: graphRun.canUpload,
              canRun: graphRun.canRun,
              disabledReason: graphRun.disabledReason,
              inputBodyPaths: graphRun.inputBodyPaths,
                  inputHeaderNames: graphRun.inputHeaderNames,
              onInstantiate: graphRun.instantiateGraph,
              onUpload: handleOpenMockUpload,
              onRun: graphRun.runGraph,
            } : undefined}
            isGraphRefreshing={isRefreshing}
            onClipNode={supportsClipboard ? handleClipNode : undefined}
            onClipNodes={supportsClipboard ? handleClipNodes : undefined}
            onClipboardDrop={supportsClipboard ? handleClipboardDrop : undefined}
            onImportFiles={supportsAuthoring ? graphFileImport.importFiles : undefined}
            onImportGraph={supportsAuthoring ? graphFileImport.openFilePicker : undefined}
            onDownloadGraph={tabs.includes('graph') ? handleOpenDownloadDialog : undefined}
            onGraphImageSaved={(fileName) => addToast(`Image saved as ${fileName}`, 'success')}
            onGraphImageError={(message) => addToast(`Image export failed: ${message}`, 'error')}
            isConnected={ws.connected}
            supportsAuthoring={supportsAuthoring}
            onCreateNode={supportsAuthoring ? graphAuthoring.openCreateNode : undefined}
            onCreateConnection={supportsAuthoring ? handleOpenCreateConnection : undefined}
            onEditNode={supportsAuthoring ? handleOpenEditNode : undefined}
            onDeleteNode={supportsAuthoring ? handleDeleteNode : undefined}
            onDeleteNodes={supportsAuthoring ? graphAuthoring.deleteNodes : undefined}
            onDeleteConnections={supportsAuthoring ? handleDeleteConnections : undefined}
            panelLayoutKey={`${leftPanelMode ?? 'closed'}|${clipboardOpen}|${helpOpen}`}
            helpPanel={supportsHelp && helpOpen ? (
              (onToggleMaximize: () => void, isMaximized: boolean) => (
                <HelpBrowser
                  activeTopic={activeHelpTopic}
                  contentProfile={helpContentProfile}
                  onNavigate={setActiveHelpTopic}
                  onClose={() => setHelpOpen(false)}
                  onToggleMaximize={onToggleMaximize}
                  isMaximized={isMaximized}
                />
              )
            ) : undefined}
          />
        </Panel>
        {supportsClipboard && clipboardOpen && (
          <>
            <Separator className={styles.resizeHandle} aria-label="Resize clipboard" />
            <Panel defaultSize={asPercent(CLIPBOARD_DEFAULT_PERCENT)} minSize="10%" maxSize="40%">
              <ClipboardSidebar
                connected={ws.connected}
                onPasteToInput={handlePasteToInput}
              />
            </Panel>
          </>
        )}
      </Group>
    </div>
  );
}
