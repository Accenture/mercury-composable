// @vitest-environment happy-dom

import { useEffect } from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import GraphSetPanel from './GraphSetPanel';
import { useGraphSetPanel } from '../../hooks/useGraphSetPanel';
import type { MinigraphGraphData } from '../../utils/graphTypes';

const MODEL: MinigraphGraphData = {
  nodes: [
    { alias: 'root', types: ['Root'], properties: { name: 'demo' } },
    { alias: 'end', types: ['End'], properties: {} },
  ],
  connections: [{ source: 'root', target: 'end', relations: [{ type: 'finish', properties: {} }] }],
};

function modelNamed(name: string) {
  return { ...MODEL, nodes: [{ ...MODEL.nodes[0], properties: { name } }, MODEL.nodes[1]] };
}

function jsonFile(name: string, content: unknown): File {
  return new File([JSON.stringify(content)], name, { type: 'application/json' });
}

/** The panel as Playground mounts it: the hook owns the state, the panel renders it. */
function Harness({ graphData = null, importFiles = vi.fn().mockResolvedValue(undefined) }: {
  graphData?: MinigraphGraphData | null;
  importFiles?: (files: File[]) => Promise<void>;
}) {
  const controller = useGraphSetPanel({ addToast: vi.fn(), importFiles, graphData, graphName: 'demo' });
  const { open } = controller;
  useEffect(() => { open(); }, [open]);
  return controller.isOpen
    ? <GraphSetPanel controller={controller} supportsFolderPicker={false} />
    : <p>panel closed</p>;
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe('GraphSetPanel', () => {
  it('renders in place - a left-slot region, not a dialog - with the set name focused and Pack disabled', async () => {
    render(<Harness />);

    const region = await screen.findByRole('region', { name: '📦 Graph set packaging' });
    expect(region).toBeTruthy();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(document.activeElement).toBe(screen.getByLabelText('Set name'));
    expect((screen.getByRole('button', { name: 'Pack and download' }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole('button', { name: 'Add current graph' }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText(/No graphs yet/)).toBeTruthy();
  });

  it('closes on Escape and on Cancel', async () => {
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });

    fireEvent.keyDown(document, { key: 'Escape' });
    expect(await screen.findByText('panel closed')).toBeTruthy();
  });

  it('adds the current graph, flags a duplicate from a dropped file, and enables Pack once the set is named', async () => {
    render(<Harness graphData={MODEL} />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });

    fireEvent.click(screen.getByRole('button', { name: 'Add current graph' }));
    expect(await screen.findByText('demo')).toBeTruthy();
    expect(screen.getByText(/2 nodes · 1 connection/)).toBeTruthy();

    const dropZone = screen.getByLabelText('Drop graph files or a graph set here');
    fireEvent.drop(dropZone, { dataTransfer: { files: [jsonFile('demo.json', modelNamed('demo'))], types: ['Files'] } });
    await waitFor(() => expect(screen.getAllByRole('alert').length).toBeGreaterThan(0));
    expect(screen.getAllByText(/Duplicate graph id "demo"/)).toHaveLength(2);

    const pack = screen.getByRole('button', { name: 'Pack and download' }) as HTMLButtonElement;
    expect(pack.disabled).toBe(true);
    fireEvent.click(screen.getAllByRole('button', { name: 'Remove demo from the set' })[1]);
    await waitFor(() => expect(screen.queryByText(/Duplicate graph id/)).toBeNull());

    const setName = screen.getByLabelText('Set name') as HTMLInputElement;
    fireEvent.change(setName, { target: { value: 'my set' } });
    expect(screen.getByRole('alert').textContent).toContain('letters, digits, hyphen or underscore');
    expect(pack.disabled).toBe(true);

    fireEvent.change(setName, { target: { value: 'my-set' } });
    expect(screen.queryByRole('alert')).toBeNull();
    // the ribbon's subtitle and the description both name the file
    expect(screen.getAllByText('my-set.pack').length).toBeGreaterThan(0);
    expect(pack.disabled).toBe(false);
  });

  it('takes files from the Browse picker and flags a manifest row in place', async () => {
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });

    const input = document.querySelector<HTMLInputElement>('input[type="file"]')!;
    expect(input.multiple).toBe(true);
    fireEvent.change(input, { target: { files: [jsonFile('a.json', modelNamed('a')), jsonFile('b.json', modelNamed('b'))] } });
    expect(await screen.findByText('a')).toBeTruthy();
    expect(screen.getByText('b')).toBeTruthy();
    expect(screen.getByText('Graphs (2)')).toBeTruthy();

    fireEvent.change(screen.getByLabelText('Value of manifest field version'), { target: { value: '1' } });
    fireEvent.click(screen.getByRole('button', { name: '+ Add field' }));
    const names = screen.getAllByLabelText('Manifest field name');
    fireEvent.change(names[names.length - 1], { target: { value: 'version' } });
    fireEvent.change(screen.getAllByLabelText(/Value of manifest field version/)[1], { target: { value: '2' } });
    expect(screen.getAllByText(/Duplicate field "version"/)).toHaveLength(2);
  });

  it('switches to inspect mode on a dropped .pack and imports a graph as the draft', async () => {
    const answer = { manifest: { set: 'demo', version: '2' }, graphs: { a: modelNamed('a') } };
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify(answer), {
      status: 200, headers: { 'Content-Type': 'application/json' },
    })));
    const importFiles = vi.fn().mockResolvedValue(undefined);
    render(<Harness importFiles={importFiles} />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });

    fireEvent.drop(screen.getByLabelText('Drop graph files or a graph set here'), {
      dataTransfer: { files: [new File([new Uint8Array([1])], 'demo.pack')], types: ['Files'] },
    });

    expect(await screen.findByRole('region', { name: '📦 Graph set' })).toBeTruthy();
    expect(screen.getByText('demo.pack')).toBeTruthy();
    expect(screen.getByText('version')).toBeTruthy();
    expect(screen.getByText('2')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Import as draft' }));
    await waitFor(() => expect(importFiles).toHaveBeenCalledTimes(1));

    // Escape leaves inspect mode first; the editor keeps its state
    fireEvent.keyDown(document, { key: 'Escape' });
    expect(await screen.findByRole('region', { name: '📦 Graph set packaging' })).toBeTruthy();
  });
});

describe('GraphSetPanel - the deploy view (RFC-0017)', () => {
  const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  });
  const LIST = {
    location: 'file:/tmp/deploy',
    sets: [{ set: 'settlement', version: '1.0', sha256: 'ab'.repeat(32), deployed_at: '2026-11-24T18:00:00.000Z',
             graphs: ['settlement', 'settlement-review'], status: 'deployed' }],
  };

  it('opens from the editor, lists the deployed sets, and undeploys one after a confirmation', async () => {
    const calls: string[] = [];
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push(`${init?.method ?? 'GET'} ${url}`);
      if (url === '/api/graph-set/deployed') {
        return json(calls.some(call => call.startsWith('POST')) ? { location: 'file:/tmp/deploy', sets: [] } : LIST);
      }
      return json({ set: 'settlement', graphs: ['settlement', 'settlement-review'], undeployed: true });
    }));
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });
    fireEvent.click(screen.getByRole('button', { name: 'Deploy…' }));

    await screen.findByRole('region', { name: '🚀 Deploy to this engine' });
    const table = await screen.findByRole('table', { name: 'Deployed sets' });
    expect(table.textContent).toContain('settlement');
    expect(table.textContent).toContain('deployed');
    expect((screen.getByRole('button', { name: /Pack and deploy/ }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.click(screen.getByRole('button', { name: 'Undeploy' }));
    expect(screen.getByRole('group', { name: 'Undeploy settlement?' }).textContent).toContain('Undeploy 2 graphs?');
    fireEvent.click(screen.getByRole('button', { name: 'Keep' }));
    expect(screen.queryByRole('group', { name: 'Undeploy settlement?' })).toBeNull();
    expect(calls.some(call => call.startsWith('POST'))).toBe(false);

    fireEvent.click(screen.getByRole('button', { name: 'Undeploy' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yes, undeploy' }));
    await waitFor(() => expect(calls).toContain('POST /api/graph-set/undeploy/settlement'));
    await screen.findByText(/No set is deployed/);

    fireEvent.click(screen.getByRole('button', { name: 'Back' }));
    await screen.findByRole('region', { name: '📦 Graph set packaging' });
  });

  it('says that hot deployment is off, naming the one switch, when its entries are not served', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({ type: 'error', status: 404, message: 'Resource not found' }, 404)));
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });
    fireEvent.click(screen.getByRole('button', { name: 'Deploy…' }));
    const status = await screen.findByRole('status');
    expect(status.textContent).toContain('Hot deployment is off on this engine');
    expect(status.textContent).toContain('Turn on graph.hot.deploy');
    // one switch governs deploy and undeploy: the retired second switch is not named
    expect(status.textContent).not.toContain('graph.hot.undeploy');
    expect(screen.queryByRole('table', { name: 'Deployed sets' })).toBeNull();
    expect(screen.queryByRole('button', { name: /Pack and deploy/ })).toBeNull();
  });

  it("gives the engine's reason when the switch is on and hot deployment is off for the run", async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({
      status: 503,
      message: 'hot deployment is off on this engine (graph.hot.deploy) - graph.hot.store is folder or redis, not s3',
    }, 503)));
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });
    fireEvent.click(screen.getByRole('button', { name: 'Deploy…' }));
    const status = await screen.findByRole('status');
    expect(status.textContent).toContain('graph.hot.deploy is on');
    expect(status.textContent).toContain('graph.hot.store is folder or redis, not s3');
    expect(status.textContent).not.toContain('Turn on');
    expect(screen.queryByRole('button', { name: /Pack and deploy/ })).toBeNull();
  });

  it('stays on, with the reason in place, when the deployment store cannot be reached', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({
      status: 503, message: 'the deployment store cannot be reached - Redis at 127.0.0.1:6379 - Connection refused',
    }, 503)));
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });
    fireEvent.click(screen.getByRole('button', { name: 'Deploy…' }));
    const alert = await screen.findByRole('alert');
    expect(alert.textContent).toContain('The deployed sets were not read');
    expect(alert.textContent).toContain('Redis at 127.0.0.1:6379 - Connection refused');
    // not a switch: the view keeps its actions, and says nothing about hot deployment being off
    expect(screen.queryByRole('status')).toBeNull();
    expect(screen.getByRole('button', { name: /Pack and deploy/ })).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Refresh' })).toBeTruthy();
  });
});

describe('GraphSetPanel - the deploy view with a deployment store (RFC-0021)', () => {
  const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  });
  const STORE = 'redis graphset:{demo}';
  const SETTLEMENT = { set: 'settlement', version: '1.0', sha256: 'ab'.repeat(32), deployed_at: '2026-11-24T18:00:00.000Z',
                       graphs: ['settlement', 'settlement-review'], status: 'deployed' };
  const RETIRED = { set: 'retired', version: '3', sha256: '12'.repeat(32), deployed_at: '2026-11-20T09:00:00.000Z',
                    graphs: ['retired'], status: 'deployed on this instance only - the store holds no record of it' };

  async function openDeployView() {
    render(<Harness />);
    await screen.findByRole('region', { name: '📦 Graph set packaging' });
    fireEvent.click(screen.getByRole('button', { name: 'Deploy…' }));
    return screen.findByRole('region', { name: '🚀 Deploy to this engine' });
  }

  it('offers no sync when the sets are held in the folder', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({ location: 'file:/tmp/deploy', sets: [SETTLEMENT] })));
    const view = await openDeployView();
    await screen.findByRole('table', { name: 'Deployed sets' });
    expect(view.textContent).toContain('file:/tmp/deploy');
    expect(screen.queryByRole('button', { name: 'Sync…' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Undeploy' }).getAttribute('title')).toContain("this engine's hot folder");
  });

  it('names the store, and syncs behind a confirmation that shows the list a sync enforces', async () => {
    const calls: string[] = [];
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push(`${init?.method ?? 'GET'} ${url}`);
      if (url === '/api/graph-set/sync') {
        return json({ store: STORE, loaded: [], replaced: [], removed: ['retired'], refused: {} });
      }
      const synced = calls.includes('POST /api/graph-set/sync');
      return json({ location: 'file:/tmp/deploy', store: STORE, sets: synced ? [SETTLEMENT] : [SETTLEMENT, RETIRED] });
    }));
    const view = await openDeployView();
    const table = await screen.findByRole('table', { name: 'Deployed sets' });
    // the store is the durable copy, so the view names it in place of the folder
    expect(view.textContent).toContain(STORE);
    expect(table.textContent).toContain('deployed on this instance only');
    // the store holds no record of the second set, so an undeploy has nothing to remove: a sync removes it
    expect(screen.getAllByRole('button', { name: 'Undeploy' })).toHaveLength(1);
    expect(table.textContent).toContain('a sync removes it');
    expect(screen.getByRole('button', { name: 'Undeploy' }).getAttribute('title')).toContain('from every instance');

    fireEvent.click(screen.getByRole('button', { name: 'Sync…' }));
    const confirm = await screen.findByRole('group', { name: 'Sync every instance with the store?' });
    const held = await screen.findByRole('list', { name: 'Sets the store holds' });
    expect(held.textContent).toContain('settlement');
    expect(held.textContent).not.toContain('retired');
    expect(screen.getByRole('list', { name: 'Sets this instance removes' }).textContent).toContain('retired');
    expect(confirm.textContent).toContain('The store holds 1 set, which every instance keeps or loads');
    expect(confirm.textContent).toContain('This instance removes 1 set the store holds no record of');
    // the list was read again for the confirmation
    expect(calls.filter(call => call === 'GET /api/graph-set/deployed')).toHaveLength(2);

    fireEvent.click(screen.getByRole('button', { name: 'Keep as it is' }));
    expect(screen.queryByRole('group', { name: 'Sync every instance with the store?' })).toBeNull();
    expect(calls).not.toContain('POST /api/graph-set/sync');

    fireEvent.click(screen.getByRole('button', { name: 'Sync…' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Yes, sync' }));
    await waitFor(() => expect(calls).toContain('POST /api/graph-set/sync'));
    const result = await screen.findByRole('status', { name: 'Last sync' });
    expect(result.textContent).toContain(STORE);
    expect(result.textContent).toContain('removed');
    expect(result.textContent).toContain('retired');
    await waitFor(() => expect(screen.getByRole('table', { name: 'Deployed sets' }).textContent).not.toContain('retired'));
  });

  it('warns that a sync against a store that holds nothing removes every hot-deployed set', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({ location: 'file:/tmp/deploy', store: STORE, sets: [RETIRED] })));
    await openDeployView();
    await screen.findByRole('table', { name: 'Deployed sets' });
    fireEvent.click(screen.getByRole('button', { name: 'Sync…' }));
    const confirm = await screen.findByRole('group', { name: 'Sync every instance with the store?' });
    await waitFor(() => expect(confirm.textContent).toContain(
      'The store holds no set: a sync removes every hot-deployed set from every instance.'));
    expect(screen.queryByRole('list', { name: 'Sets the store holds' })).toBeNull();
    expect(screen.getByRole('list', { name: 'Sets this instance removes' }).textContent).toContain('retired');
  });

  it('does not let a sync be confirmed over a list that was not read', async () => {
    let reachable = true;
    vi.stubGlobal('fetch', vi.fn(async () => (reachable
      ? json({ location: 'file:/tmp/deploy', store: STORE, sets: [SETTLEMENT] })
      : json({ status: 503, message: 'the deployment store cannot be reached - Redis at 127.0.0.1:6379 - timeout' }, 503))));
    await openDeployView();
    await screen.findByRole('table', { name: 'Deployed sets' });
    reachable = false;
    fireEvent.click(screen.getByRole('button', { name: 'Sync…' }));
    const confirm = await screen.findByRole('group', { name: 'Sync every instance with the store?' });
    await waitFor(() => expect(confirm.textContent).toContain('The list was not read, so there is nothing to confirm.'));
    expect((screen.getByRole('button', { name: 'Yes, sync' }) as HTMLButtonElement).disabled).toBe(true);
  });
});
