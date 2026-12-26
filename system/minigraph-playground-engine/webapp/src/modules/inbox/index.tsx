import { Navigate, Route, Routes } from 'react-router';
import type { Shell } from '../../shell/api';
import History from './components/History';
import Layout from './components/Layout';
import MessageView from './components/MessageView';
import { Transcripts, TranscriptView } from './components/Transcripts';
import Waiting from './components/Waiting';
import { InboxProvider } from './InboxContext';
import { HISTORY_ROUTE, INBOX_ROUTE, TRANSCRIPTS_ROUTE } from './routes';

/**
 * The Inbox module: the page of the ask-a-person protocol's Inbox dashboard. It calls the
 * Inbox Dashboard API (`docs/guides/inbox-dashboard-api.md`) through the shell's request and
 * stream helpers, and holds nothing that answers a question: the dashboard keeps each
 * question's resume link and sends the reply itself.
 *
 * The provider is above the routes, so the stream and what the page has read survive a move
 * between the module's views.
 */
export default function InboxModule({ shell }: { shell: Shell }) {
  return (
    <InboxProvider shell={shell}>
      <Layout>
        <Routes>
          <Route path={INBOX_ROUTE} element={<Waiting />} />
          <Route path={`${INBOX_ROUTE}/messages/:id`} element={<MessageView />} />
          <Route path={HISTORY_ROUTE} element={<History />} />
          <Route path={TRANSCRIPTS_ROUTE} element={<Transcripts />} />
          <Route path={`${TRANSCRIPTS_ROUTE}/:conversation`} element={<TranscriptView />} />
          <Route path="*" element={<Navigate to={INBOX_ROUTE} replace />} />
        </Routes>
      </Layout>
    </InboxProvider>
  );
}
