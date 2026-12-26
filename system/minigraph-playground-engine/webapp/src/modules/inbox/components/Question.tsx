import { useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { InboxError } from '../client';
import { useInbox } from '../InboxContext';
import {
  accepted, answersOf, EMPTY_DRAFT, factsOf, reasonOf, screeningOf, shortTime, unanswered, valueText,
  type Draft, type Drafts,
} from '../model';
import { caseTranscriptsRoute, transcriptRoute } from '../routes';
import type { InboxComment, Item, Outcome, Row } from '../types';
import Comments from './Comments';
import styles from '../inbox.module.css';

function Facts({ context }: { context: unknown }) {
  const facts = factsOf(context);
  if (facts.length === 0) {
    return null;
  }
  return (
    <dl className={styles.facts}>
      {facts.map(([name, value]) => (
        <div key={name} className={styles.fact}>
          <dt>{name}</dt>
          <dd>{value}</dd>
        </div>
      ))}
    </dl>
  );
}

interface ItemFieldProps {
  item: Item;
  draft: Draft;
  disabled: boolean;
  onChange: (draft: Draft) => void;
}

/** One item with the control for its kind - a yes and a no, the options, or a text field - and a note. */
function ItemField({ item, draft, disabled, onChange }: ItemFieldProps) {
  const choices = item.kind === 'yes_no'
    ? [{ value: 'true', label: 'Yes' }, { value: 'false', label: 'No' }]
    : item.kind === 'choice' ? item.options ?? [] : null;
  return (
    <fieldset className={styles.item} disabled={disabled}>
      <legend className={styles.prompt}>{item.prompt}</legend>
      <Facts context={item.context} />
      {choices !== null && choices.map(choice => (
        <label key={choice.value} className={styles.check}>
          <input
            type="radio"
            name={`item-${item.id}`}
            value={choice.value}
            checked={draft.value === choice.value}
            onChange={() => onChange({ ...draft, value: choice.value })}
          />
          {choice.label}
        </label>
      ))}
      {choices === null && (
        <textarea
          className={styles.input}
          rows={3}
          aria-label={item.prompt}
          value={draft.value}
          onChange={event => onChange({ ...draft, value: event.target.value })}
        />
      )}
      <label className={styles.field}>
        A note (optional)
        <input
          type="text"
          className={styles.input}
          value={draft.note}
          onChange={event => onChange({ ...draft, note: event.target.value })}
        />
      </label>
    </fieldset>
  );
}

function stateLine(row: Row): string {
  switch (row.state) {
    case 'pending':
      return `An answer by ${row.pending_by ?? 'somebody'} is with the engine since ${shortTime(row.pending_at)}.`;
    case 'answered': {
      const by = row.answered_by;
      return by
        ? `Answered by ${by.id} (${by.kind}) through ${by.via} at ${shortTime(row.answered_at)}.`
        : `Answered at ${shortTime(row.answered_at)}.`;
    }
    case 'expired':
      return `Expired at ${shortTime(row.expires_at)}: it can no longer be answered.`;
    default:
      return row.expires_at ? `Open. It expires at ${shortTime(row.expires_at)}.` : 'Open.';
  }
}

function assignmentLine(row: Row): string | null {
  const screening = screeningOf(row);
  if (screening === 'ai-first') {
    return 'An AI agent screens this question first.';
  }
  if (screening === 'handed-over') {
    return `Handed over to ${row.assigned_to}.`;
  }
  return row.assigned_to ? `Assigned to ${row.assigned_to}.` : null;
}

interface QuestionProps {
  row: Row;
  /** the answer message that stands for the question, once it has arrived */
  answer: Row | null;
  comments: readonly InboxComment[];
  /** the notifications that name the question, oldest first */
  notifications: readonly Row[];
  /** reads the question with what belongs to it once more */
  onReadAgain: () => void;
}

/**
 * A question: what is asked and the facts shown with it, each item with its control while the
 * question is open, the answer once it stands, and below it the comments, what followed and the
 * way to the transcript.
 *
 * A submit makes the question pending. The engine's outcome decides what comes next: accepted,
 * the question is answered once the engine's answer message arrives; refused, the reason is
 * shown and the question is open again, with what the person filled in.
 */
export default function Question({ row, answer, comments, notifications, onReadAgain }: QuestionProps) {
  const inbox = useInbox();
  const [drafts, setDrafts] = useState<Drafts>({});
  const [sending, setSending] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<Outcome | null>(null);

  const items = Array.isArray(row.message.items) ? row.message.items : [];
  const assignment = assignmentLine(row);
  const given = Array.isArray(answer?.message.answers) ? answer.message.answers : [];
  const conversation = typeof row.message.conversation === 'string' ? row.message.conversation : '';

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (unanswered(items, drafts).length > 0) {
      setProblem('Answer every item first');
      return;
    }
    setSending(true);
    setProblem(null);
    setOutcome(null);
    try {
      const result = await inbox.client.answer(row.id, answersOf(items, drafts));
      inbox.takeRows([result.message]);
      setOutcome(result.outcome);
    } catch (error) {
      setProblem(error instanceof InboxError ? error.message : 'the inbox could not be reached');
      // somebody else may have answered meanwhile, or the question expired
      onReadAgain();
    } finally {
      setSending(false);
    }
  };

  return (
    <article className={styles.card}>
      <h2 className={styles.cardTitle}>{row.summary ?? 'A question'}</h2>
      {typeof row.message.description === 'string' && <p className={styles.rowText}>{row.message.description}</p>}
      <p className={styles.rowMeta}>
        {row.graph_id ?? 'no graph'} · {row.correlation_id ?? 'no correlation id'}
        {row.node && ` · node ${row.node}`}
        {row.turn !== null && ` · turn ${row.turn}`}
        {` · asked ${shortTime(row.sent_at)}`}
      </p>
      <p className={styles.state} data-state={row.state ?? undefined} role="status">{stateLine(row)}</p>
      {assignment && <p className={styles.rowMeta}>{assignment}</p>}

      {typeof row.message.details === 'string' && <p className={styles.text}>{row.message.details}</p>}
      <Facts context={row.message.context} />

      {(row.state === 'open' || row.state === 'pending') && (
        <form className={styles.form} onSubmit={submit} aria-label="Your answer">
          {items.map(item => (
            <ItemField
              key={item.id}
              item={item}
              draft={drafts[item.id] ?? EMPTY_DRAFT}
              disabled={sending || row.state === 'pending'}
              onChange={draft => setDrafts(held => ({ ...held, [item.id]: draft }))}
            />
          ))}
          {row.state === 'open' && (
            <button type="submit" className={`${styles.button} ${styles.primary}`} disabled={sending}>
              {sending ? 'Sending…' : 'Send the answer'}
            </button>
          )}
        </form>
      )}

      {row.state === 'expired' && items.length > 0 && (
        <ul className={styles.answers}>
          {items.map(item => <li key={item.id}>{item.prompt}</li>)}
        </ul>
      )}

      {row.state === 'answered' && (
        <dl className={styles.answers} aria-label="The answer">
          {items.map(item => {
            const entry = given.find(one => one.id === item.id);
            return (
              <div key={item.id} className={styles.fact}>
                <dt>{item.prompt}</dt>
                <dd>
                  {entry ? valueText(item, entry.value) : 'no answer was recorded here'}
                  {entry?.note && <span className={styles.rowMeta}> · {entry.note}</span>}
                </dd>
              </div>
            );
          })}
        </dl>
      )}

      {problem && <p className={styles.problem} role="alert">{problem}.</p>}
      {outcome && accepted(outcome) && row.state === 'pending' && (
        <p className={styles.notice} role="status">
          The engine accepted the answer. The question shows as answered here once the engine's answer message
          has arrived.
        </p>
      )}
      {outcome && !accepted(outcome) && (
        <p className={styles.problem} role="alert">
          The engine did not accept the answer: {reasonOf(outcome)}. The question is open again.
        </p>
      )}

      <Comments questionId={row.id} comments={comments} onReadAgain={onReadAgain} />

      {notifications.length > 0 && (
        <section className={styles.section} aria-label="What followed">
          <h3 className={styles.heading}>What followed</h3>
          <ol className={styles.comments}>
            {notifications.map(notification => (
              <li key={notification.id} className={styles.comment}>
                <p className={styles.rowMeta}>{shortTime(notification.sent_at)}</p>
                <p><strong>{notification.summary ?? 'A notification'}</strong></p>
                {typeof notification.message.details === 'string' && (
                  <p className={styles.text}>{notification.message.details}</p>
                )}
              </li>
            ))}
          </ol>
        </section>
      )}

      {(conversation || row.correlation_id) && (
        <p className={styles.section}>
          <Link
            className={styles.link}
            to={conversation ? transcriptRoute(conversation) : caseTranscriptsRoute(row.correlation_id ?? '')}
          >
            The transcript of this case
          </Link>
        </p>
      )}
    </article>
  );
}
