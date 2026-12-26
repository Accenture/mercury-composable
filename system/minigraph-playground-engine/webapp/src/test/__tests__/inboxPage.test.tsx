// @vitest-environment happy-dom

/**
 * The Inbox page as a whole: the shell with its request and stream helpers, the registry, the
 * module loaded as the shell loads it, and a stand-in for the dashboard in place of the server
 * (`src/modules/inbox/__tests__/standIn.ts`). A test of a whole page lives here, outside the
 * shell's and the modules' folders, since it is the one place that may hold both.
 */
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { UiConfig } from '../../shell/api';
import App from '../../shell/App';
import { forgetLoadedModules } from '../../shell/ModuleHost';
import { MODULES } from '../../modules';
import { StandIn } from '../../modules/inbox/__tests__/standIn';
import type { Item } from '../../modules/inbox/types';

const PRODUCTION: UiConfig = { dev: false, name: 'order-service', panelName: '', modules: ['inbox'] };

const JANE = { kind: 'human', id: 'jane.doe', via: 'inbox-dashboard' };
const AUTOPILOT = { kind: 'ai', id: 'autopilot', via: 'simple-inbox' };

const CLAUSE_ITEMS: Item[] = [
  { id: 'go', kind: 'yes_no', prompt: 'Go ahead with the supplier?' },
  {
    id: 'wording', kind: 'choice', prompt: 'Which wording applies?',
    options: [{ value: '1', label: 'Keep the template' }, { value: '2', label: 'Accept the supplier\'s wording' }],
  },
  { id: 'note', kind: 'text', prompt: 'What should the supplier be told?' },
];

let dashboard: StandIn;

/** Opens the page at a path, on the stand-in. */
function openPage(path: string, config: UiConfig = PRODUCTION) {
  window.history.pushState({}, '', path);
  return render(<App config={config} modules={MODULES} />);
}

function listed(container: HTMLElement = document.body): string[] {
  return Array.from(container.querySelectorAll('ul > li > a')).map(link => link.textContent ?? '');
}

function pathsOf(method: string, path: RegExp): string[] {
  return dashboard.callsTo(method, path).map(call => call.path);
}

/** The replays that the page asked for: the list's calls that carry a cursor. */
function replays(): string[] {
  return pathsOf('GET', /\/messages$/).filter(path => path.includes('since='));
}

/** Closes the page, as a reload does before it opens it again. */
function closePage(): void {
  cleanup();
  forgetLoadedModules();
}

/** Fills in the three items of the clause question. */
function fillClause(container: HTMLElement = document.body): void {
  const page = within(container);
  fireEvent.click(within(page.getByRole('group', { name: 'Go ahead with the supplier?' })).getByLabelText('No'));
  fireEvent.click(within(page.getByRole('group', { name: 'Which wording applies?' })).getByLabelText('Accept the supplier\'s wording'));
  fireEvent.change(page.getByRole('textbox', { name: 'What should the supplier be told?' }), { target: { value: 'Accepted as drafted' } });
}

beforeEach(() => {
  dashboard = new StandIn();
  window.localStorage.clear();
  vi.stubGlobal('fetch', dashboard.request);
});

afterEach(() => {
  cleanup();
  forgetLoadedModules();
  vi.unstubAllGlobals();
});

describe('the Inbox page - reaching it', () => {
  it('is listed on the home view outside development and is loaded when it is opened', async () => {
    dashboard.ask({ summary: 'Clause 14 differs from the template' });
    openPage('/');

    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('order-service');
    expect(dashboard.calls).toEqual([]);
    fireEvent.click(screen.getByRole('link', { name: 'Inbox' }));

    expect(await screen.findByText('Clause 14 differs from the template')).toBeTruthy();
    expect(window.location.pathname).toBe('/inbox');
    expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Inbox');
    // the way back to the home view, which is what the root shows here
    expect(within(screen.getByRole('navigation', { name: 'Other views' })).getByRole('link', { name: 'Home' })
      .getAttribute('href')).toBe('/');
  });

  it('asks for the configuration, opens the stream, and reads a list only after the stream is ready', async () => {
    dashboard.ask();
    openPage('/inbox');
    await screen.findByRole('list');

    expect(dashboard.calls.slice(0, 2).map(call => call.path)).toEqual(['/api/inbox/config', '/api/inbox/events']);
    expect(dashboard.calls.slice(2).map(call => call.path).sort())
      .toEqual(['/api/inbox/messages?state=open', '/api/inbox/messages?state=pending']);
    expect(screen.getByRole('status', { name: 'Connection' }).textContent).toBe('live');
  });

  it('opens a view at its own address, as a reload does, and leads an unknown address to the inbox', async () => {
    dashboard.notify('The contract was sent back');
    openPage('/inbox/history');
    expect(await screen.findByText('The contract was sent back')).toBeTruthy();
    cleanup();

    openPage('/inbox/nowhere');
    await screen.findByRole('region', { name: 'Questions that wait' });
    expect(window.location.pathname).toBe('/inbox');
  });

  it('shows the dashboard\'s title, in the page and in the browser\'s tab', async () => {
    dashboard.title = 'Decisions';
    openPage('/inbox');
    expect((await screen.findByRole('heading', { level: 1, name: 'Decisions' })).textContent).toBe('Decisions');
    await waitFor(() => expect(document.title).toBe('Decisions'));
  });

  it('is absent where the engine does not offer it', () => {
    openPage('/inbox', { ...PRODUCTION, modules: [] });
    expect(window.location.pathname).toBe('/');
    expect(screen.queryByRole('link', { name: 'Inbox' })).toBeNull();
    expect(dashboard.calls).toEqual([]);
  });

  it('lists the Playground\'s views beside it in development, and no home view', async () => {
    openPage('/inbox', { dev: true, name: 'playground', panelName: '', modules: ['playground', 'inbox'] });
    const others = await screen.findByRole('navigation', { name: 'Other views' });
    expect(Array.from(others.querySelectorAll('a')).map(link => [link.textContent, link.getAttribute('href')]))
      .toEqual([['Minigraph', '/'], ['JSON-Path', '/json-path']]);
  });

  it('says so when the dashboard does not answer, and reads it again when asked', async () => {
    dashboard.failNext('GET', /\/config$/, 503, 'the inbox is not available');
    dashboard.ask({ summary: 'Clause 14 differs from the template' });
    openPage('/inbox');

    expect((await screen.findByRole('alert')).textContent).toContain('The inbox did not answer: the inbox is not available.');
    expect(pathsOf('GET', /\/events$/)).toEqual([]);
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Clause 14 differs from the template')).toBeTruthy();
  });

  it('shows nothing of an inbox that asks for a sign-in, and opens no stream', async () => {
    dashboard.auth = 'oauth2';
    dashboard.ask({ summary: 'Clause 14 differs from the template' });
    openPage('/inbox');

    expect((await screen.findByRole('alert')).textContent).toContain('asks its users to sign in');
    expect(screen.queryByText('Clause 14 differs from the template')).toBeNull();
    expect(dashboard.calls.map(call => call.path)).toEqual(['/api/inbox/config']);
  });
});

describe('the Inbox page - the questions that wait', () => {
  it('lists them newest first, and follows the stream: a new one appears and an answered one leaves', async () => {
    const first = dashboard.ask({ summary: 'First question' });
    dashboard.ask({ summary: 'Second question' });
    openPage('/inbox');
    await screen.findByText('Second question');
    expect(listed().map(text => text.replace(/Question.*|A decision.*/, ''))).toEqual(['Second question', 'First question']);

    dashboard.ask({ summary: 'Third question' });
    expect(await screen.findByText('Third question')).toBeTruthy();
    dashboard.answerArrives(first.id, AUTOPILOT, [{ id: 'go', value: true }]);
    await waitFor(() => expect(screen.queryByText('First question')).toBeNull());
    expect(pathsOf('GET', /\/messages$/)).toHaveLength(2);
  });

  it('says that no question is waiting', async () => {
    openPage('/inbox');
    expect(await screen.findByText('No question is waiting.')).toBeTruthy();
  });

  it('shows who is to answer: an agent first, a hand-over, an assignment, an answer that is with the engine', async () => {
    dashboard.ask({ summary: 'Screened', screening: 'ai' });
    const handed = dashboard.ask({ summary: 'Handed over', screening: 'ai' });
    const assigned = dashboard.ask({ summary: 'Assigned' });
    const pending = dashboard.ask({ summary: 'Being answered' });
    dashboard.commentArrives(handed.id, AUTOPILOT, '@human the knowledge base holds no rule', 'human');
    dashboard.commentArrives(assigned.id, JANE, 'Sam, can you take this?', 'sam.lee');
    await dashboard.request(`/api/inbox/messages/${pending.id}/answer`, {
      method: 'POST', headers: { 'X-Inbox-User': 'jane.doe' }, body: JSON.stringify({ answers: [{ id: 'go', value: true }] }),
    });
    openPage('/inbox');

    const row = async (summary: string) => (await screen.findByText(summary)).closest('a')!.textContent;
    expect(await row('Screened')).toContain('an AI agent screens it first');
    expect(await row('Handed over')).toContain('handed over to human');
    expect(await row('Assigned')).toContain('assigned to sam.lee');
    expect(await row('Being answered')).toContain('an answer by jane.doe is with the engine');
  });

  it('asks the dashboard for a search once the typing pauses', async () => {
    dashboard.ask({ summary: 'Clause 14 differs from the template' });
    dashboard.ask({ summary: 'Order 77 exceeds the limit', graph_id: 'order-assistant' });
    openPage('/inbox');
    await screen.findByText('Order 77 exceeds the limit');

    fireEvent.change(screen.getByRole('searchbox', { name: 'Search' }), { target: { value: 'order' } });
    await waitFor(() => expect(pathsOf('GET', /\/messages$/)).toContain('/api/inbox/messages?state=open&q=order'));
    expect(await screen.findByText('Order 77 exceeds the limit')).toBeTruthy();
    expect(screen.queryByText('Clause 14 differs from the template')).toBeNull();

    fireEvent.change(screen.getByRole('searchbox', { name: 'Search' }), { target: { value: 'nothing like it' } });
    expect(await screen.findByText('No waiting question matches.')).toBeTruthy();
  });

  it('narrows what it has read by graph and by screening', async () => {
    dashboard.ask({ summary: 'Clause 14 differs from the template' });
    dashboard.ask({ summary: 'Order 77 exceeds the limit', graph_id: 'order-assistant', screening: 'both' });
    openPage('/inbox');
    await screen.findByText('Order 77 exceeds the limit');
    const before = dashboard.calls.length;

    fireEvent.change(screen.getByRole('combobox', { name: 'Graph' }), { target: { value: 'order-assistant' } });
    expect(screen.queryByText('Clause 14 differs from the template')).toBeNull();
    fireEvent.change(screen.getByRole('combobox', { name: 'Graph' }), { target: { value: '' } });
    fireEvent.change(screen.getByRole('combobox', { name: 'Screening' }), { target: { value: 'human' } });
    expect(screen.queryByText('Order 77 exceeds the limit')).toBeNull();
    expect(screen.getByText('Clause 14 differs from the template')).toBeTruthy();
    expect(dashboard.calls.length).toBe(before);
  });

  it('lists what is assigned to the person once they gave their name, and names them in every call', async () => {
    const mine = dashboard.ask({ summary: 'For Jane' });
    dashboard.ask({ summary: 'For nobody' });
    dashboard.commentArrives(mine.id, AUTOPILOT, 'over to Jane', 'jane.doe');
    openPage('/inbox');
    await screen.findByText('For nobody');
    const check = screen.getByRole('checkbox', { name: 'Assigned to me' }) as HTMLInputElement;
    expect(check.disabled).toBe(true);

    fireEvent.change(screen.getByRole('textbox', { name: 'Your name' }), { target: { value: 'jane.doe' } });
    expect(check.disabled).toBe(false);
    fireEvent.click(check);

    await waitFor(() => expect(screen.queryByText('For nobody')).toBeNull());
    expect(screen.getByText('For Jane')).toBeTruthy();
    const asked = dashboard.callsTo('GET', /\/messages$/).find(call => call.path.includes('assigned_to=jane.doe'));
    expect(asked?.headers['x-inbox-user']).toBe('jane.doe');
    expect(window.localStorage.getItem('inbox.name')).toBe('jane.doe');
  });

  it('reads an inbox of several hundred questions a page at a time', async () => {
    for (let index = 1; index <= 250; index += 1) {
      dashboard.ask({ summary: `Question number ${index}` });
    }
    openPage('/inbox');
    await screen.findByText('Question number 250');
    expect(listed()).toHaveLength(100);
    expect(screen.queryByText('Question number 150')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: 'Show older questions' }));
    await screen.findByText('Question number 51');
    expect(listed()).toHaveLength(200);
    fireEvent.click(screen.getByRole('button', { name: 'Show older questions' }));
    await screen.findByText('Question number 1');
    expect(listed()).toHaveLength(250);
    expect(screen.queryByRole('button', { name: 'Show older questions' })).toBeNull();

    // a question that changes below what the page has read is not shown out of its place
    cleanup();
    forgetLoadedModules();
    openPage('/inbox');
    await screen.findByText('Question number 250');
    const old = dashboard.calls.find(call => call.path === '/api/inbox/messages?state=open')!;
    expect(old).toBeTruthy();
    dashboard.commentArrives(dashboard.row('1'.padStart(32, '0')).id, AUTOPILOT, 'over to a person', 'human');
    dashboard.ask({ summary: 'Question number 251' });
    await screen.findByText('Question number 251');
    expect(screen.queryByText('Question number 1')).toBeNull();
    expect(listed()).toHaveLength(101);
  });

  it('keeps how far a list was read while the person looks at a question', async () => {
    for (let index = 1; index <= 120; index += 1) {
      dashboard.ask({ summary: `Question number ${index}` });
    }
    openPage('/inbox');
    await screen.findByText('Question number 120');
    fireEvent.click(screen.getByRole('button', { name: 'Show older questions' }));
    await screen.findByText('Question number 1');
    const calls = pathsOf('GET', /\/messages$/).length;

    fireEvent.click(screen.getByText('Question number 1'));
    await screen.findByRole('form', { name: 'Your answer' });
    fireEvent.click(screen.getByRole('link', { name: '← The inbox' }));

    expect(await screen.findByText('Question number 1')).toBeTruthy();
    expect(listed()).toHaveLength(120);
    expect(pathsOf('GET', /\/messages$/).length).toBe(calls);
  });
});

describe('the Inbox page - a question', () => {
  it('shows what is asked, the details and the facts, and each item with the control for its kind', async () => {
    const question = dashboard.ask({
      summary: 'Clause 14 differs from the template',
      description: 'Contract review: a clause needs the owner\'s decision',
      details: 'The supplier\'s draft limits liability to the contract value.',
      context: { contract: 'C-2041', value: 120000 },
      correlation_id: 'contract101',
      items: CLAUSE_ITEMS,
      expires_at: '2026-12-24T07:30:20.000Z',
    });
    openPage(`/inbox/messages/${question.id}`);

    expect((await screen.findByRole('heading', { level: 2 })).textContent).toBe('Clause 14 differs from the template');
    expect(screen.getByText('The supplier\'s draft limits liability to the contract value.')).toBeTruthy();
    expect(screen.getByText('C-2041')).toBeTruthy();
    expect(screen.getByText('120000')).toBeTruthy();
    expect(screen.getByRole('status', { name: '' }).textContent).toContain('Open. It expires at');
    expect(within(screen.getByRole('group', { name: 'Go ahead with the supplier?' })).getAllByRole('radio')).toHaveLength(2);
    expect(within(screen.getByRole('group', { name: 'Which wording applies?' })).getAllByRole('radio')).toHaveLength(2);
    expect(screen.getByRole('textbox', { name: 'What should the supplier be told?' })).toBeTruthy();
  });

  it('sends the answer, shows the question as pending, and as answered when the answer message arrives', async () => {
    const question = dashboard.ask({ summary: 'Clause 14 differs from the template', items: CLAUSE_ITEMS });
    openPage('/inbox');
    fireEvent.change(await screen.findByRole('textbox', { name: 'Your name' }), { target: { value: 'jane.doe' } });
    fireEvent.click(await screen.findByText('Clause 14 differs from the template'));
    await screen.findByRole('form', { name: 'Your answer' });

    fireEvent.click(screen.getByRole('button', { name: 'Send the answer' }));
    expect((await screen.findByText('Answer every item first.')).getAttribute('role')).toBe('alert');
    expect(dashboard.replies).toEqual([]);

    fillClause();
    fireEvent.change(within(screen.getByRole('group', { name: 'Which wording applies?' })).getByLabelText('A note (optional)'), {
      target: { value: 'Agreed with legal' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Send the answer' }));

    expect(await screen.findByText(/An answer by jane\.doe is with the engine since/)).toBeTruthy();
    expect(screen.getByText(/The engine accepted the answer\./)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Send the answer' })).toBeNull();
    expect(dashboard.replies).toEqual([{
      question: question.id,
      answers: [
        { id: 'go', value: false },
        { id: 'wording', value: '2', note: 'Agreed with legal' },
        { id: 'note', value: 'Accepted as drafted' },
      ],
      answered_by: JANE,
    }]);

    dashboard.answerArrives(question.id, JANE, dashboard.replies[0].answers);
    expect(await screen.findByText(/Answered by jane\.doe \(human\) through inbox-dashboard at/)).toBeTruthy();
    const answer = screen.getByLabelText('The answer');
    expect(answer.textContent).toContain('Go ahead with the supplier?No');
    expect(answer.textContent).toContain('Which wording applies?Accept the supplier\'s wording · Agreed with legal');
    expect(answer.textContent).toContain('What should the supplier be told?Accepted as drafted');
    expect(screen.queryByText(/The engine accepted the answer\./)).toBeNull();
    expect(screen.queryByRole('form', { name: 'Your answer' })).toBeNull();
  });

  it('shows a refusal with the engine\'s reason, and the question open again with what was filled in', async () => {
    const question = dashboard.ask({ items: CLAUSE_ITEMS });
    dashboard.engineSays(400, { type: 'error', status: 400, message: 'answer note does not fit its item' });
    openPage(`/inbox/messages/${question.id}`);
    await screen.findByRole('form', { name: 'Your answer' });
    fillClause();
    fireEvent.click(screen.getByRole('button', { name: 'Send the answer' }));

    expect((await screen.findByText(/The engine did not accept the answer/)).textContent)
      .toBe('The engine did not accept the answer: answer note does not fit its item. The question is open again.');
    expect(screen.getByRole('button', { name: 'Send the answer' })).toBeTruthy();
    expect((screen.getByRole('textbox', { name: 'What should the supplier be told?' }) as HTMLTextAreaElement).value)
      .toBe('Accepted as drafted');
    expect(dashboard.row(question.id).state).toBe('open');

    // the second try is accepted, and the refusal is no longer shown
    fireEvent.click(screen.getByRole('button', { name: 'Send the answer' }));
    expect(await screen.findByText(/The engine accepted the answer\./)).toBeTruthy();
    expect(screen.queryByText(/The engine did not accept the answer/)).toBeNull();
    expect(dashboard.replies).toHaveLength(2);
  });

  it('says so in the dashboard\'s words when somebody else was first, and shows the question as it stands', async () => {
    const question = dashboard.ask({ items: CLAUSE_ITEMS });
    openPage(`/inbox/messages/${question.id}`);
    await screen.findByRole('form', { name: 'Your answer' });
    fillClause();
    dashboard.failNext('POST', /\/answer$/, 409, 'the question is not open any more');
    fireEvent.click(screen.getByRole('button', { name: 'Send the answer' }));

    expect((await screen.findByText('the question is not open any more.')).getAttribute('role')).toBe('alert');
    expect(dashboard.replies).toEqual([]);
    await waitFor(() => expect(pathsOf('GET', /\/messages\/[0-9a-f]+$/)).toHaveLength(2));
  });

  it('keeps two pages on one question in step: the second sees the first one\'s answer and cannot send its own', async () => {
    const question = dashboard.ask({ summary: 'Clause 14 differs from the template', items: CLAUSE_ITEMS });
    const first = openPage(`/inbox/messages/${question.id}`).container;
    const second = openPage(`/inbox/messages/${question.id}`).container;
    await within(first).findByRole('form', { name: 'Your answer' });
    await within(second).findByRole('form', { name: 'Your answer' });
    fireEvent.change(within(first).getByRole('textbox', { name: 'Your name' }), { target: { value: 'jane.doe' } });

    fillClause(first);
    fireEvent.click(within(first).getByRole('button', { name: 'Send the answer' }));

    expect(await within(second).findByText(/An answer by jane\.doe is with the engine since/)).toBeTruthy();
    expect(within(second).queryByRole('button', { name: 'Send the answer' })).toBeNull();
    expect((within(second).getByRole('group', { name: 'Which wording applies?' }) as HTMLFieldSetElement).disabled).toBe(true);
    expect(within(second).queryByText(/The engine accepted the answer\./)).toBeNull();

    dashboard.answerArrives(question.id, JANE, dashboard.replies[0].answers);
    expect(await within(first).findByText(/Answered by jane\.doe/)).toBeTruthy();
    expect(await within(second).findByText(/Answered by jane\.doe/)).toBeTruthy();
    expect(dashboard.replies).toHaveLength(1);
  });

  it('shows an expired question without a form', async () => {
    const question = dashboard.ask({ items: CLAUSE_ITEMS, expires_at: '2026-12-22T07:00:30.000Z' });
    dashboard.expire(question.id);
    openPage(`/inbox/messages/${question.id}`);

    expect(await screen.findByText(/Expired at .*: it can no longer be answered\./)).toBeTruthy();
    expect(screen.queryByRole('form', { name: 'Your answer' })).toBeNull();
    expect(screen.getByText('Which wording applies?')).toBeTruthy();
  });

  it('shows the comments of every gateway as they arrive, and what followed the question', async () => {
    const question = dashboard.ask({ screening: 'ai' });
    dashboard.commentArrives(question.id, AUTOPILOT, '@human the knowledge base holds no earlier decision', 'human');
    openPage(`/inbox/messages/${question.id}`);

    const comments = await screen.findByRole('region', { name: 'Comments' });
    expect(await within(comments).findByText('@human the knowledge base holds no earlier decision')).toBeTruthy();
    expect(comments.textContent).toContain('autopilot (ai, through simple-inbox)');
    expect(comments.textContent).toContain('asks human to follow up');
    expect(screen.getByText('Handed over to human.')).toBeTruthy();

    dashboard.commentArrives(question.id, { kind: 'human', id: 'sam.lee', via: 'simple-inbox' }, 'I will take it');
    expect(await within(comments).findByText('I will take it')).toBeTruthy();
    dashboard.answerArrives(question.id, JANE, [{ id: 'go', value: true }]);
    dashboard.notify('The contract was sent back to the supplier', 'Nothing further is needed from you.', question.id);
    const followed = await screen.findByRole('region', { name: 'What followed' });
    expect(followed.textContent).toContain('The contract was sent back to the supplier');
    expect(followed.textContent).toContain('Nothing further is needed from you.');
  });

  it('writes a comment that asks somebody to follow up, and shows it once', async () => {
    const question = dashboard.ask();
    openPage(`/inbox/messages/${question.id}`);
    const comments = await screen.findByRole('region', { name: 'Comments' });
    fireEvent.change(screen.getByRole('textbox', { name: 'Your name' }), { target: { value: 'sam.lee' } });
    const send = within(comments).getByRole('button', { name: 'Add the comment' }) as HTMLButtonElement;
    expect(send.disabled).toBe(true);

    fireEvent.change(within(comments).getByLabelText('Add a comment'), { target: { value: 'Jane, can you take this?' } });
    fireEvent.change(within(comments).getByLabelText('Ask somebody to follow up (optional)'), { target: { value: 'jane.doe' } });
    fireEvent.click(send);

    expect(await within(comments).findByText('Jane, can you take this?')).toBeTruthy();
    expect(await screen.findByText('Assigned to jane.doe.')).toBeTruthy();
    expect(within(comments).getAllByRole('listitem')).toHaveLength(1);
    expect(comments.textContent).toContain('sam.lee (human, through inbox-dashboard)');
    expect((within(comments).getByLabelText('Add a comment') as HTMLTextAreaElement).value).toBe('');
    expect(dashboard.callsTo('POST', /\/comments$/)[0].body).toEqual({ text: 'Jane, can you take this?', refer_to: 'jane.doe' });
  });

  it('keeps a comment that could not be published in the field, and has the person read the comments first', async () => {
    const question = dashboard.ask();
    openPage(`/inbox/messages/${question.id}`);
    const comments = await screen.findByRole('region', { name: 'Comments' });
    fireEvent.change(within(comments).getByLabelText('Add a comment'), { target: { value: 'A note' } });
    dashboard.failNext('POST', /\/comments$/, 503, 'the comment could not be published');
    fireEvent.click(within(comments).getByRole('button', { name: 'Add the comment' }));

    expect((await within(comments).findByRole('alert')).textContent)
      .toBe('the comment could not be published. The comment may still arrive: read the comments above before you send it again.');
    expect((within(comments).getByLabelText('Add a comment') as HTMLTextAreaElement).value).toBe('A note');
    await waitFor(() => expect(pathsOf('GET', /\/messages\/[0-9a-f]+$/)).toHaveLength(2));
  });

  it('leads to the transcript of the case, and shows a conversation with its turns', async () => {
    const question = dashboard.ask({ correlation_id: 'contract101', conversation: '0f8e7d6c5b4a39281706f5e4d3c2b1a0' });
    dashboard.conversations.push({
      conversation: {
        conversation: '0f8e7d6c5b4a39281706f5e4d3c2b1a0', correlation_id: 'contract101', graph_id: 'contract-review',
        node: 'review', model: 'the-model', status: 'open', turns: 1, started_at: '2026-12-22T07:29:00.000Z',
        input_tokens: 1200, output_tokens: 300, system: 'You review contracts.', tools: [{ name: 'ask_person' }],
      },
      turns: [{
        turn: 1, status: 'tool_use', stop_reason: 'tool_use', started_at: '2026-12-22T07:29:00.000Z',
        input_tokens: 1200, output_tokens: 300, trace_id: 'trace-1',
        request: [{ role: 'user', content: 'Review clause 14' }],
        response: [{ type: 'text', text: 'The clause differs from the template.' }],
        calls: [{ id: 'c1', name: 'ask_person', input: {} }],
      }],
    });
    openPage(`/inbox/messages/${question.id}`);
    fireEvent.click(await screen.findByRole('link', { name: 'The transcript of this case' }));

    expect((await screen.findByRole('heading', { level: 2 })).textContent).toBe('contract-review · review');
    expect(window.location.pathname).toBe('/inbox/transcripts/0f8e7d6c5b4a39281706f5e4d3c2b1a0');
    const turn = screen.getByRole('article', { name: 'Turn 1' });
    expect(turn.textContent).toContain('Review clause 14');
    expect(turn.textContent).toContain('The clause differs from the template.');
    expect(screen.getByText('You review contracts.')).toBeTruthy();

    fireEvent.click(screen.getByRole('link', { name: '← The transcripts' }));
    expect(await screen.findByText('contract-review · review')).toBeTruthy();
    fireEvent.change(screen.getByRole('textbox', { name: 'Correlation id' }), { target: { value: 'another-case' } });
    fireEvent.click(screen.getByRole('button', { name: 'Show' }));
    expect(await screen.findByText('No conversation matches.')).toBeTruthy();
    expect(window.location.search).toBe('?correlation_id=another-case');
  });

  it('leads a question without a conversation to the transcripts of its correlation id', async () => {
    const question = dashboard.ask({ correlation_id: 'contract101' });
    openPage(`/inbox/messages/${question.id}`);
    expect((await screen.findByRole('link', { name: 'The transcript of this case' })).getAttribute('href'))
      .toBe('/inbox/transcripts?correlation_id=contract101');
  });

  it('says that the inbox holds no such message', async () => {
    openPage(`/inbox/messages/${'f'.repeat(32)}`);
    expect((await screen.findByRole('alert')).textContent).toBe('The inbox holds no such message.');
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull();
  });
});

describe('the Inbox page - a device that goes away', () => {
  it('comes back with its cursor and is told what changed meanwhile', async () => {
    const question = dashboard.ask({ summary: 'Clause 14 differs from the template' });
    openPage('/inbox');
    await screen.findByText('Clause 14 differs from the template');
    const cursor = dashboard.cursor;

    dashboard.reachable(false);
    await waitFor(() => expect(screen.getByRole('status', { name: 'Connection' }).textContent).toBe('reconnecting'));
    // while the device is away: another question is asked, and the first one is answered elsewhere
    dashboard.ask({ summary: 'Order 77 exceeds the limit' });
    dashboard.answerArrives(question.id, AUTOPILOT, [{ id: 'go', value: true }]);
    expect(screen.getByText('Clause 14 differs from the template')).toBeTruthy();
    dashboard.reachable(true);

    expect(await screen.findByText('Order 77 exceeds the limit', {}, { timeout: 4000 })).toBeTruthy();
    await waitFor(() => expect(screen.queryByText('Clause 14 differs from the template')).toBeNull());
    expect(screen.getByRole('status', { name: 'Connection' }).textContent).toBe('live');
    expect(pathsOf('GET', /\/events$/).slice(-1)).toEqual([`/api/inbox/events?since=${cursor}`]);
    // the stream told it all: the list was not read again
    expect(pathsOf('GET', /\/messages$/)).toHaveLength(2);
  }, 10_000);
});

describe('the Inbox page - unread', () => {
  it('asks for no attention on a device\'s first visit, and marks what arrives after it until it is opened', async () => {
    dashboard.ask({ summary: 'Asked before the visit' });
    openPage('/inbox');
    await screen.findByText('Asked before the visit');
    expect(screen.queryByLabelText('unread')).toBeNull();
    expect(document.title).toBe('Inbox');

    dashboard.ask({ summary: 'Asked after the visit' });
    const fresh = (await screen.findByText('Asked after the visit')).closest('a')!;
    expect(within(fresh).getByLabelText('unread')).toBeTruthy();
    expect(screen.getByLabelText('1 unread').textContent).toBe('1');
    await waitFor(() => expect(document.title).toBe('(1) Inbox'));

    fireEvent.click(fresh);
    await screen.findByRole('form', { name: 'Your answer' });
    await waitFor(() => expect(document.title).toBe('Inbox'));
    fireEvent.click(screen.getByRole('link', { name: '← The inbox' }));
    await screen.findByText('Asked after the visit');
    expect(screen.queryByLabelText('unread')).toBeNull();
    // a first visit has no baseline to read from, and holds everything since: a stream that comes
    // back reads no replay either
    dashboard.dropStreams();
    await waitFor(() => expect(dashboard.openStreams).toBe(1), { timeout: 4000 });
    dashboard.ask({ summary: 'Asked after the break' });
    await screen.findByText('Asked after the break');
    expect(replays()).toEqual([]);
  }, 10_000);

  it('counts the same after a reload, on a question\'s page as on the inbox', async () => {
    const first = dashboard.ask({ summary: 'Asked before the visit' });
    openPage('/inbox');
    await screen.findByText('Asked before the visit');
    const baseline = dashboard.cursor;
    dashboard.ask({ summary: 'Asked after the visit' });
    dashboard.notify('The nightly run is done');
    await waitFor(() => expect(document.title).toBe('(2) Inbox'));
    closePage();

    // a question's page reads no list: what is unread comes from the replay since the baseline
    openPage(`/inbox/messages/${first.id}`);
    await screen.findByRole('form', { name: 'Your answer' });
    await waitFor(() => expect(document.title).toBe('(2) Inbox'));
    expect(screen.getByLabelText('2 unread').textContent).toBe('2');
    expect(replays()).toEqual([`/api/inbox/messages?since=${baseline}`]);
    closePage();

    // the inbox lists the questions that wait and no notification, and counts it all the same
    openPage('/inbox');
    await screen.findByText('Asked after the visit');
    await waitFor(() => expect(document.title).toBe('(2) Inbox'));
    closePage();

    // what was opened stays read
    openPage('/inbox/history');
    fireEvent.click((await screen.findByText('The nightly run is done')).closest('a')!);
    await waitFor(() => expect(document.title).toBe('(1) Inbox'));
    closePage();
    openPage(`/inbox/messages/${first.id}`);
    await screen.findByRole('form', { name: 'Your answer' });
    await waitFor(() => expect(document.title).toBe('(1) Inbox'));
  });

  it('reads what changed since the baseline a page at a time, and shows no list row for it', async () => {
    openPage('/inbox');
    await screen.findByText('No question is waiting.');
    closePage();
    // nothing changed after the baseline: a reload reads no replay
    openPage('/inbox');
    await screen.findByText('No question is waiting.');
    expect(replays()).toEqual([]);
    closePage();
    const first = dashboard.ask({ summary: 'Asked while the device was away' });
    for (let count = 1; count <= 230; count += 1) {
      dashboard.notify(`Run ${count} is done`);
    }

    openPage(`/inbox/messages/${first.id}`);
    await screen.findByRole('form', { name: 'Your answer' });
    // the question is read where it is opened; the notifications ask for attention
    await waitFor(() => expect(document.title).toBe('(230) Inbox'));
    expect(replays()).toEqual([
      '/api/inbox/messages?since=0', '/api/inbox/messages?since=100', '/api/inbox/messages?since=200',
    ]);

    // the inbox shows what its list has read, and not a row that the replay brought
    fireEvent.click(screen.getByRole('link', { name: '← The inbox' }));
    await screen.findByText('Asked while the device was away');
    expect(listed()).toHaveLength(1);
  });

  it('reads the replay again when the stream comes back, after a replay that failed', async () => {
    openPage('/inbox');
    await screen.findByText('No question is waiting.');
    closePage();
    dashboard.notify('The nightly run is done');

    dashboard.failNext('GET', /\/messages$/, 503, 'the inbox is busy');
    openPage('/inbox/transcripts');
    await waitFor(() => expect(replays()).toHaveLength(1));
    expect(document.title).toBe('Inbox');

    dashboard.dropStreams();
    await waitFor(() => expect(document.title).toBe('(1) Inbox'), { timeout: 4000 });
    expect(replays()).toEqual(['/api/inbox/messages?since=0', '/api/inbox/messages?since=0']);
  }, 10_000);

  it('reads what follows a question while the question is open on the page', async () => {
    const question = dashboard.ask({ summary: 'Clause 14 differs from the template' });
    openPage(`/inbox/messages/${question.id}`);
    await screen.findByRole('form', { name: 'Your answer' });

    dashboard.answerArrives(question.id, JANE, [{ id: 'go', value: true }]);
    dashboard.notify('The contract was sent back to the supplier', undefined, question.id);
    await screen.findByRole('region', { name: 'What followed' });
    dashboard.notify('The nightly run is done');

    await waitFor(() => expect(document.title).toBe('(1) Inbox'));
    expect(screen.getByLabelText('1 unread')).toBeTruthy();
  });

  it('is the device\'s own state: it is kept in the browser and nothing of it is sent', async () => {
    openPage('/inbox');
    await screen.findByText('No question is waiting.');
    dashboard.ask({ summary: 'Asked after the visit' });
    await screen.findByLabelText('unread');
    cleanup();
    forgetLoadedModules();

    openPage('/inbox');
    expect(within((await screen.findByText('Asked after the visit')).closest('a')!).getByLabelText('unread')).toBeTruthy();
    expect(dashboard.calls.every(call => call.method === 'GET')).toBe(true);
    expect(JSON.parse(window.localStorage.getItem('inbox.seen')!)).toEqual({ upTo: 0, ids: [] });
  });
});

describe('the Inbox page - the history', () => {
  it('lists every question, answer and notification newest first, and leads each to its question', async () => {
    const question = dashboard.ask({ summary: 'Clause 14 differs from the template' });
    dashboard.answerArrives(question.id, JANE, [{ id: 'go', value: true }]);
    dashboard.notify('The contract was sent back', undefined, question.id);
    openPage('/inbox');
    fireEvent.click(await screen.findByRole('link', { name: 'History' }));

    await screen.findByText('The contract was sent back');
    const rows = Array.from(document.querySelectorAll('ul > li > a'));
    expect(rows.map(link => link.querySelector('span')!.textContent)).toEqual([
      'The contract was sent back',
      'An answer by jane.doe to: Clause 14 differs from the template',
      'Clause 14 differs from the template',
    ]);
    expect(rows.map(link => link.getAttribute('href'))).toEqual(Array(3).fill(`/inbox/messages/${question.id}`));
    expect(rows[2].textContent).toContain('question · answered');
    expect(pathsOf('GET', /\/messages$/)).toContain('/api/inbox/messages');
  });

  it('searches as the inbox does, and marks everything as read when asked', async () => {
    openPage('/inbox/history');
    await screen.findByText('The inbox holds no message yet.');
    dashboard.notify('The contract was sent back');
    dashboard.notify('The order was placed');
    await screen.findByText('The order was placed');
    expect(screen.getAllByLabelText('unread')).toHaveLength(2);
    expect(screen.getByLabelText('2 unread')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: 'Mark everything as read' }));
    expect(screen.queryByLabelText('unread')).toBeNull();
    expect(screen.queryByLabelText('2 unread')).toBeNull();

    fireEvent.change(screen.getByRole('searchbox', { name: 'Search' }), { target: { value: 'ORDER' } });
    await waitFor(() => expect(pathsOf('GET', /\/messages$/)).toContain('/api/inbox/messages?q=ORDER'));
    expect(await screen.findByText('The order was placed')).toBeTruthy();
    expect(screen.queryByText('The contract was sent back')).toBeNull();
  });

  it('shows a notification that names no question on a page of its own', async () => {
    const notification = dashboard.notify('The nightly run is done', 'Twelve contracts were reviewed.');
    openPage('/inbox/history');
    fireEvent.click(await screen.findByText('The nightly run is done'));

    expect((await screen.findByRole('heading', { level: 2 })).textContent).toBe('The nightly run is done');
    expect(screen.getByText('Twelve contracts were reviewed.')).toBeTruthy();
    expect(window.location.pathname).toBe(`/inbox/messages/${notification.id}`);
    expect(screen.queryByRole('link', { name: 'The question it belongs to' })).toBeNull();
  });
});
