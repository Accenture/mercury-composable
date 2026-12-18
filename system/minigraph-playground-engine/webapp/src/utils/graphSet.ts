import { GRAPH_ID_RULE, isValidGraphId, validateGraphModel } from './graphFile';

/** The dev-mode endpoints of ADR-0027 WP4: the engine packs and reads a graph set. */
export const PACK_PATH = '/api/graph-set/pack';
export const UNPACK_PATH = '/api/graph-set/unpack';
/** Hot deployment (RFC-0017): production entries behind the engine's one switch, which the panel calls like any client. */
export const DEPLOY_PATH = '/api/graph-set/deploy';
export const DEPLOYED_PATH = '/api/graph-set/deployed';
/** The administrator's command of an engine whose sets are held in a deployment store (RFC-0021). */
export const SYNC_PATH = '/api/graph-set/sync';
export function undeployPath(setName: string): string {
  return `/api/graph-set/undeploy/${encodeURIComponent(setName)}`;
}
/** The digest the caller expects, from the field's ledger; the engine refuses a body whose digest differs. */
export const DIGEST_HEADER = 'X-Graph-Set-SHA256';
/** The engine's one switch for deploy, undeploy and the list, named in the hint when hot deployment is off. */
export const HOT_DEPLOY_KEY = 'graph.hot.deploy';

/** A graph set's file is `<set>.pack`. */
export const PACK_EXTENSION = '.pack';
const JSON_EXTENSION = '.json';

/** Manifest fields the engine writes itself; the panel refuses them as caller fields. */
export const SET_FIELD = 'set';
export const GRAPH_ID_FIELD = 'graph_id';
const PACKAGER_FIELDS = new Set(['format', 'format_version']);

/** Fields the manifest editor suggests with an empty value; a blank value is never sent. */
export const SUGGESTED_MANIFEST_FIELDS = ['version', 'description'] as const;

/** Where an entry came from - the list says so, and the current graph may be re-added over itself. */
export type GraphSetEntrySource = 'file' | 'draft' | 'set';

export interface GraphSetEntry {
  /** A stable row key: duplicates share an id but never a key. */
  key: number;
  /** The graph id, which names the entry `<graph-id>.json` in the set. */
  id: string;
  /** What the entry is shown as: the file name, or the graph's name for the current draft. */
  label: string;
  /** The model exactly as read; it is sent to the engine unchanged. */
  model: Record<string, unknown>;
  /** The root node's "name" property, when it has one. */
  name: string | null;
  nodeCount: number;
  connectionCount: number;
  source: GraphSetEntrySource;
}

export interface ManifestRow {
  key: number;
  name: string;
  value: string;
}

/** The graph id a `<graph-id>.json` file name carries, or '' when the file is not a `.json`. */
export function entryIdFromFileName(fileName: string): string {
  const trimmed = fileName.trim();
  if (!trimmed.toLowerCase().endsWith(JSON_EXTENSION)) return '';
  return trimmed.slice(0, trimmed.length - JSON_EXTENSION.length);
}

/** True for a `.pack` file, by its extension - the drop zone switches to inspect mode on one. */
export function isPackFile(file: File): boolean {
  return file.name.toLowerCase().endsWith(PACK_EXTENSION);
}

export function packFileName(setName: string): string {
  return `${setName}${PACK_EXTENSION}`;
}

/** The set name is required and names the file, so it follows the engine's file-name rule. */
export function validateSetName(setName: string): string | null {
  const trimmed = setName.trim();
  if (trimmed === '') return 'A set name is required - it names the set and its file.';
  if (!isValidGraphId(trimmed)) return `A set name uses ${GRAPH_ID_RULE}.`;
  return null;
}

/**
 * What the engine would refuse an entry for, flagged in place so the list can be fixed before
 * packing: an id that breaks the file-name rule, a root name that differs from the id (the engine's
 * D6 rule: the root node is named after the graph id), and an id used by more than one entry.
 */
export function entryIssues(entries: readonly GraphSetEntry[]): Map<number, string> {
  const issues = new Map<number, string>();
  const byId = new Map<string, number>();
  for (const entry of entries) {
    byId.set(entry.id, (byId.get(entry.id) ?? 0) + 1);
  }
  for (const entry of entries) {
    if (!isValidGraphId(entry.id)) {
      issues.set(entry.key, `The graph id uses ${GRAPH_ID_RULE}; name the file <graph-id>.json.`);
    } else if (entry.name !== null && entry.name !== entry.id) {
      issues.set(entry.key, `The root node's name "${entry.name}" differs from the graph id.`);
    } else if ((byId.get(entry.id) ?? 0) > 1) {
      issues.set(entry.key, `Duplicate graph id "${entry.id}" - remove one.`);
    }
  }
  return issues;
}

/**
 * The manifest rows' problems, keyed by row: a row with a blank name and a blank value is ignored,
 * a value needs a name, the fields the engine writes itself are refused (as the engine refuses
 * them), a name is used once, and `graph_id` names a graph of the set. A named row with a blank
 * value is not sent, so it is not an error: the suggested rows start that way.
 */
export function manifestRowIssues(rows: readonly ManifestRow[], entryIds: ReadonlySet<string>): Map<number, string> {
  const issues = new Map<number, string>();
  const seen = new Map<string, number>();
  for (const row of rows) {
    const name = row.name.trim();
    if (name !== '') seen.set(name, (seen.get(name) ?? 0) + 1);
  }
  for (const row of rows) {
    const name = row.name.trim();
    const value = row.value.trim();
    if (name === '' && value === '') continue;
    if (name === '') {
      issues.set(row.key, 'A value needs a field name.');
    } else if (name === SET_FIELD) {
      issues.set(row.key, `"${SET_FIELD}" is written from the set name.`);
    } else if (PACKAGER_FIELDS.has(name)) {
      issues.set(row.key, `"${name}" is written by the packager.`);
    } else if ((seen.get(name) ?? 0) > 1) {
      issues.set(row.key, `Duplicate field "${name}".`);
    } else if (name === GRAPH_ID_FIELD && value !== '' && !entryIds.has(value)) {
      issues.set(row.key, `"${value}" is not a graph of the set.`);
    }
  }
  return issues;
}

export interface PackRequest {
  manifest: Record<string, string>;
  graphs: Record<string, Record<string, unknown>>;
}

/**
 * The body of `POST /api/graph-set/pack`: the set name travels as `manifest.set`, the caller
 * fields follow in row order (a blank value is left out), and the graphs are keyed by id.
 * Build it only when `entryIssues` and `manifestRowIssues` are empty and the set name is valid.
 */
export function buildPackRequest(
  setName: string,
  rows: readonly ManifestRow[],
  entries: readonly GraphSetEntry[],
): PackRequest {
  const manifest: Record<string, string> = { [SET_FIELD]: setName.trim() };
  for (const row of rows) {
    const name = row.name.trim();
    const value = row.value.trim();
    if (name !== '' && value !== '') manifest[name] = value;
  }
  const graphs: Record<string, Record<string, unknown>> = {};
  for (const entry of entries) {
    graphs[entry.id] = entry.model;
  }
  return { manifest, graphs };
}

export interface InspectedGraph {
  id: string;
  model: Record<string, unknown>;
  name: string | null;
  nodeCount: number;
  connectionCount: number;
}

/** What `POST /api/graph-set/unpack` answered, in the order the package holds it. */
export interface InspectedSet {
  manifest: Record<string, string>;
  graphs: InspectedGraph[];
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * Read the unpack endpoint's answer, `{manifest: {k: v}, graphs: {id: model}}`. The engine has
 * already checked the set, so a graph that fails the file validation here is a shape the panel does
 * not understand, reported as such rather than shown half-rendered.
 */
export function parseUnpackAnswer(value: unknown): InspectedSet {
  if (!isRecord(value) || !isRecord(value.manifest) || !isRecord(value.graphs)) {
    throw new Error("The answer is not a graph set: expected 'manifest' and 'graphs'.");
  }
  const manifest: Record<string, string> = {};
  for (const [key, field] of Object.entries(value.manifest)) {
    if (typeof field !== 'string') {
      throw new Error(`Manifest field '${key}' is not text.`);
    }
    manifest[key] = field;
  }
  const graphs: InspectedGraph[] = [];
  for (const [id, model] of Object.entries(value.graphs)) {
    const result = validateGraphModel(model);
    if (!result.ok) {
      throw new Error(`Graph '${id}': ${result.error}`);
    }
    graphs.push({ id, model: result.model, name: result.name, nodeCount: result.nodeCount, connectionCount: result.connectionCount });
  }
  return { manifest, graphs };
}

/**
 * The manifest editor's rows for a set read back: the caller fields in the package's order, the
 * fields the engine writes (`set`, `format`, `format_version`) left out, so the set packs again
 * as it was - or edited - under the name the editor shows.
 */
export function manifestRowsOf(manifest: Record<string, string>, nextKey: () => number): ManifestRow[] {
  return Object.entries(manifest)
    .filter(([name]) => name !== SET_FIELD && !PACKAGER_FIELDS.has(name))
    .map(([name, value]) => ({ key: nextKey(), name, value }));
}


// ── Hot deployment (RFC-0017) ───────────────────────────────────────────────────────────────────

export interface AdvisoryRoute {
  graph: string;
  route: string;
  /** `known` here (local or in the Event-over-HTTP map), `unknown`, or `remote` through the node's `server.url`. */
  status: string;
  server?: string;
}

export interface AdvisoryExtension {
  graph: string;
  target: string;
  /** `known`, `unknown`, or `private` - another set's subgraph, which only its own set reaches. */
  status: string;
}

/** What `POST /api/graph-set/deploy` answered. */
export interface DeploymentAnswer {
  set: string;
  version: string;
  sha256: string;
  graphs: string[];
  deployedAt: string;
  /** False when the same bytes were already deployed and nothing moved. */
  changed: boolean;
  replaced: { version: string; sha256: string } | null;
  routes: AdvisoryRoute[];
  extensions: AdvisoryExtension[];
}

/** One row of `GET /api/graph-set/deployed`. */
export interface DeployedSetRow {
  set: string;
  version: string;
  sha256: string;
  deployedAt: string;
  graphs: string[];
  /** `deployed`, or `not deployed - ` and the reason on this instance. */
  status: string;
}

export interface DeployedList {
  location: string;
  /**
   * The deployment store that holds the sets (RFC-0021), as the engine describes it, or null when the folder
   * at `location` is the durable copy. With a store the rows are the store's records, the same on every
   * instance, and the folder is this instance's working copy.
   */
  store: string | null;
  sets: DeployedSetRow[];
}

/** What `POST /api/graph-set/sync` answered: what the pass did on the instance that took the call. */
export interface SyncAnswer {
  store: string;
  loaded: string[];
  replaced: string[];
  removed: string[];
  /** The sets this instance refused, each with the reason. */
  refused: { set: string; reason: string }[];
}

function text(value: unknown): string {
  return typeof value === 'string' ? value : value == null ? '' : String(value);
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.map(text) : [];
}

function advisoryRows<T>(value: unknown, fields: ReadonlyArray<string>): T[] {
  if (!Array.isArray(value)) return [];
  return value.filter(isRecord).map(row => {
    const result: Record<string, string> = {};
    for (const field of fields) {
      if (row[field] != null) result[field] = text(row[field]);
    }
    return result as unknown as T;
  });
}

/** Read the deploy endpoint's answer; a shape the panel does not understand is reported, not shown half-rendered. */
export function parseDeployAnswer(value: unknown): DeploymentAnswer {
  if (!isRecord(value) || typeof value.set !== 'string' || typeof value.sha256 !== 'string') {
    throw new Error("The answer is not a deployment: expected 'set' and 'sha256'.");
  }
  const advisory = isRecord(value.advisory) ? value.advisory : {};
  const replaced = isRecord(value.replaced)
    ? { version: text(value.replaced.version), sha256: text(value.replaced.sha256) }
    : null;
  return {
    set: value.set,
    version: text(value.version),
    sha256: value.sha256,
    graphs: strings(value.graphs),
    deployedAt: text(value.deployed_at),
    changed: value.changed !== false,
    replaced,
    routes: advisoryRows<AdvisoryRoute>(advisory.routes, ['graph', 'route', 'status', 'server']),
    extensions: advisoryRows<AdvisoryExtension>(advisory.extensions, ['graph', 'target', 'status']),
  };
}

/** Read the list endpoint's answer, `{location, sets: [...]}`. */
export function parseDeployedList(value: unknown): DeployedList {
  if (!isRecord(value) || !Array.isArray(value.sets)) {
    throw new Error("The answer is not a list of deployed sets: expected 'sets'.");
  }
  const sets: DeployedSetRow[] = value.sets.filter(isRecord).map(row => ({
    set: text(row.set),
    version: text(row.version),
    sha256: text(row.sha256),
    deployedAt: text(row.deployed_at),
    graphs: strings(row.graphs),
    status: text(row.status),
  }));
  const store = typeof value.store === 'string' && value.store !== '' ? value.store : null;
  return { location: text(value.location), store, sets };
}

/** Read the sync endpoint's answer, `{store, loaded, replaced, removed, refused: {set: reason}}`. */
export function parseSyncAnswer(value: unknown): SyncAnswer {
  if (!isRecord(value) || !Array.isArray(value.loaded) || !Array.isArray(value.removed)) {
    throw new Error("The answer is not a sync result: expected 'loaded' and 'removed'.");
  }
  const refused = isRecord(value.refused)
    ? Object.entries(value.refused).map(([set, reason]) => ({ set, reason: text(reason) }))
    : [];
  return {
    store: text(value.store),
    loaded: strings(value.loaded),
    replaced: strings(value.replaced),
    removed: strings(value.removed),
    refused,
  };
}

/** Whether a row's set is registered on the instance that answered. */
export function isDeployed(row: DeployedSetRow): boolean {
  return row.status === 'deployed';
}

/**
 * Whether a row is a set this instance runs and the store holds no record of - an undeploy it missed, or a
 * store that lost the set. The engine keeps it until a sync, which removes it; an undeploy answers 404.
 */
export function isOnlyHere(row: DeployedSetRow): boolean {
  return row.status.startsWith('deployed on this instance only');
}

/**
 * What a refused call to a deployment entry means for the view:
 * - `not-served`: the URL answers 404 like any unknown path. With the switch off the function never registers
 *   and REST automation skips the entry at startup; an application older than the entry answers the same, and
 *   so does the sync entry of an engine whose sets are held in a folder.
 * - `off`: 503 and the engine's words - the switch is on and the engine turned hot deployment off for this
 *   run (its folder refused, or the store it is told to use not installed); the message gives the reason.
 * - `refused`: everything else, shown in place as the engine words it. That includes a 503 of another cause,
 *   a deployment store that cannot be reached: nothing changed and the call can be repeated, so the view
 *   stays as it is (RFC-0021 - a 503 had one meaning before).
 */
export type RefusalKind = 'not-served' | 'off' | 'refused';

const OFF_MARKER = 'hot deployment is off on this engine';

export function refusalKind(status: number, message: string): RefusalKind {
  if (status === 404 && !/\bis not deployed\b/.test(message)) return 'not-served';
  if (status === 503 && message.includes(OFF_MARKER)) return 'off';
  return 'refused';
}

/** The reason the engine gives after its off message, or null when it gives none: `... (graph.hot.deploy) - <reason>`. */
export function offReasonOf(message: string): string | null {
  const at = message.indexOf(OFF_MARKER);
  if (at < 0) return null;
  const dash = message.indexOf(' - ', at + OFF_MARKER.length);
  const reason = dash < 0 ? '' : message.slice(dash + 3).trim();
  return reason === '' ? null : reason;
}

/** The SHA-256 of a package as hex, computed in the browser so the digest can go to the ledger from the same screen. */
export async function sha256Hex(bytes: Uint8Array<ArrayBuffer>): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('');
}

/** A digest shortened for a table cell: its first 12 hex digits and an ellipsis. */
export function shortDigest(sha256: string): string {
  return sha256.length > 12 ? `${sha256.slice(0, 12)}…` : sha256;
}
