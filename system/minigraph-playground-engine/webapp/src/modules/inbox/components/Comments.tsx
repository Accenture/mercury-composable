import { useId, useState, type FormEvent } from 'react';
import { InboxError } from '../client';
import { NAME_MAX } from '../identity';
import { useInbox } from '../InboxContext';
import { shortTime } from '../model';
import type { InboxComment } from '../types';
import styles from '../inbox.module.css';

/** The most characters of a comment, as the API takes one. */
export const COMMENT_MAX = 10_000;

interface CommentsProps {
  questionId: string;
  comments: readonly InboxComment[];
  /** reads the question again: after a comment that may or may not have been kept */
  onReadAgain: () => void;
}

/**
 * The comments on a question - of every gateway, oldest first - and the field to add one. A
 * comment may ask somebody to follow up: a person, an agent, or `human` or `ai` for a
 * hand-over that names nobody.
 */
export default function Comments({ questionId, comments, onReadAgain }: CommentsProps) {
  const inbox = useInbox();
  const [text, setText] = useState('');
  const [referTo, setReferTo] = useState('');
  const [sending, setSending] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const names = useId();

  const send = async (event: FormEvent) => {
    event.preventDefault();
    const written = text.trim();
    if (written === '') {
      return;
    }
    setSending(true);
    setProblem(null);
    try {
      const result = await inbox.client.comment(questionId, written, referTo.trim() || undefined);
      inbox.takeComments([result.comment]);
      inbox.takeRows([result.message]);
      setText('');
      setReferTo('');
    } catch (error) {
      const said = error instanceof InboxError ? error.message : 'the inbox could not be reached';
      if (error instanceof InboxError && (error.status === 503 || error.status === 0)) {
        // the broker may have taken the comment although the call failed: a second send would
        // write a second comment, so the person reads what is there first
        setProblem(`${said}. The comment may still arrive: read the comments above before you send it again`);
        onReadAgain();
      } else {
        setProblem(said);
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <section className={styles.section} aria-label="Comments">
      <h3 className={styles.heading}>Comments</h3>
      {comments.length === 0 && <p className={styles.quiet}>No comment yet.</p>}
      {comments.length > 0 && (
        <ol className={styles.comments}>
          {comments.map(comment => (
            <li key={comment.id} className={styles.comment}>
              <p className={styles.rowMeta}>
                <strong>{comment.author}</strong> ({comment.kind}, through {comment.via}) · {shortTime(comment.created_at)}
              </p>
              <p className={styles.text}>{comment.text}</p>
              {comment.refer_to && <p className={styles.rowMeta}>asks {comment.refer_to} to follow up</p>}
            </li>
          ))}
        </ol>
      )}

      <form className={styles.form} onSubmit={send}>
        <label className={styles.field}>
          Add a comment
          <textarea
            className={styles.input}
            rows={3}
            maxLength={COMMENT_MAX}
            value={text}
            onChange={event => setText(event.target.value)}
          />
        </label>
        <label className={styles.field}>
          Ask somebody to follow up (optional)
          <input
            type="text"
            className={styles.input}
            list={names}
            maxLength={NAME_MAX}
            value={referTo}
            placeholder="a name, or human or ai"
            onChange={event => setReferTo(event.target.value)}
          />
          <datalist id={names}>
            <option value="human" />
            <option value="ai" />
          </datalist>
        </label>
        <button type="submit" className={styles.button} disabled={sending || text.trim() === ''}>
          {sending ? 'Sending…' : 'Add the comment'}
        </button>
        {problem && <p className={styles.problem} role="alert">{problem}.</p>}
      </form>
    </section>
  );
}
