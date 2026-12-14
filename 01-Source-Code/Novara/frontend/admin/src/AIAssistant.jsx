import React, { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import AIResponse from '../../shared/AIResponse';
import {
  ArrowUp,
  Check,
  ChevronDown,
  History,
  MessageSquareText,
  Pencil,
  Plus,
  RotateCcw,
  SquarePen,
  Trash2,
  X,
} from 'lucide-react';
import { api, errorMessage } from '../../shared/api';
import { useAuth } from '../../shared/Auth';
import { Modal } from '../../shared/UI';
import './assistant.css';

const endpoint = '/admin/assistant/conversations';
const starters = [
  'How is my store performing?',
  'What are our best-selling products?',
  'Which products have low inventory?',
  'What would you recommend to improve sales?',
];
// HTML is disabled; react-markdown also rejects unsafe URL protocols.
function Answer({ content, animate, onProgress, onComplete }) {
  const [visible, setVisible] = useState(() => (animate ? 0 : content.length));
  const revealing = animate && visible < content.length;

  useEffect(() => {
    if (!animate) return;
    const preference = window.matchMedia('(prefers-reduced-motion: reduce)');
    let frame;
    const finish = () => {
      cancelAnimationFrame(frame);
      setVisible(content.length);
      onComplete();
    };
    if (preference.matches) {
      finish();
      return;
    }
    // Keep emoji and combined characters intact; batch updates at roughly 30fps.
    const boundaries = Array.from(
      new Intl.Segmenter(undefined, { granularity: 'grapheme' }).segment(content),
      ({ index, segment }) => index + segment.length,
    );
    const duration = Math.min(6000, Math.max(300, (boundaries.length / 240) * 1000));
    const start = performance.now();
    let lastPaint = 0;
    const tick = (now) => {
      const progress = Math.min(1, (now - start) / duration);
      if (progress === 1) {
        finish();
        return;
      }
      if (now - lastPaint >= 32) {
        setVisible(boundaries[Math.max(0, Math.floor(progress * boundaries.length) - 1)] || 0);
        lastPaint = now;
      }
      frame = requestAnimationFrame(tick);
    };
    const onPreferenceChange = () => {
      if (preference.matches) finish();
    };
    preference.addEventListener('change', onPreferenceChange);
    frame = requestAnimationFrame(tick);
    return () => {
      cancelAnimationFrame(frame);
      preference.removeEventListener('change', onPreferenceChange);
    };
  }, [animate, content, onComplete]);

  useLayoutEffect(() => {
    if (animate) onProgress();
  }, [animate, visible, onProgress]);

  return (
    <div className="ai-answer" aria-busy={revealing} translate="no" dir="auto">
      <AIResponse>
        {revealing ? content.slice(0, visible) : content}
      </AIResponse>
    </div>
  );
}
export default function AIAssistant() {
  const { user } = useAuth();
  const [conversations, setConversations] = useState([]),
    [selected, setSelected] = useState(null);
  const [messages, setMessages] = useState([]),
    [draft, setDraft] = useState(''),
    [days, setDays] = useState(30);
  const [loading, setLoading] = useState(true),
    [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const [historyOpen, setHistoryOpen] = useState(false),
    [dialog, setDialog] = useState(null),
    [title, setTitle] = useState('');
  const [page, setPage] = useState(0),
    [more, setMore] = useState(false),
    [older, setOlder] = useState(false);
  const [listError, setListError] = useState('');
  const [revealId, setRevealId] = useState(null);
  const end = useRef(),
    messageList = useRef(),
    followBottom = useRef(true),
    input = useRef(),
    generation = useRef(0),
    pending = useRef(null),
    loadingOlder = useRef(false),
    sending = useRef(false);
  const followReply = useCallback(() => {
    if (followBottom.current && messageList.current) {
      messageList.current.scrollTop = messageList.current.scrollHeight;
    }
  }, []);
  const finishReveal = useCallback(() => setRevealId(null), []);
  async function loadList(nextPage = 0) {
    try {
      const { data } = await api.get(endpoint, { params: { page: nextPage } });
      setConversations((previous) => (nextPage ? [...previous, ...data] : data));
      setMore(data.length === 50);
      setPage(nextPage);
      setListError('');
      return data;
    } catch (e) {
      setListError(errorMessage(e));
      return [];
    }
  }
  async function openConversation(conversation) {
    const version = ++generation.current;
    setSelected(conversation);
    setRevealId(null);
    followBottom.current = true;
    setMessages([]);
    setLoading(true);
    setError('');
    setHistoryOpen(false);
    pending.current = null;
    try {
      const { data } = await api.get(`${endpoint}/${conversation.id}`);
      if (version !== generation.current) return;
      setSelected(data.conversation);
      setMessages(data.messages);
      setOlder(data.messages.length === 50);
    } catch (e) {
      if (version === generation.current) setError(errorMessage(e));
    } finally {
      if (version === generation.current) setLoading(false);
    }
  }
  useEffect(() => {
    let mounted = true;
    loadList().then(() => {
      if (mounted) setLoading(false);
    });
    return () => {
      mounted = false;
      generation.current++;
    };
  }, []);
  useEffect(() => {
    if (!loadingOlder.current && followBottom.current)
      end.current?.scrollIntoView({ block: 'end', behavior: 'instant' });
    loadingOlder.current = false;
  }, [messages.length, busy]);
  function newConversation() {
    generation.current++;
    setSelected(null);
    setRevealId(null);
    followBottom.current = true;
    setMessages([]);
    setDraft('');
    setError('');
    setOlder(false);
    setHistoryOpen(false);
    setLoading(false);
    pending.current = null;
    input.current?.focus();
  }
  async function send(text = draft, retryId = null) {
    if (sending.current || (!text.trim() && !retryId)) return;
    sending.current = true;
    setRevealId(null);
    followBottom.current = true;
    setBusy(true);
    setError('');
    let conversation = selected;
    try {
      if (!conversation) {
        conversation = (await api.post(endpoint)).data;
        setSelected(conversation);
      }
      if (!retryId && (!pending.current || pending.current.content !== text.trim()))
        pending.current = { content: text.trim(), requestId: crypto.randomUUID(), days };
      if (!retryId) {
        setMessages((previous) => [
          ...previous.filter((m) => !m.optimistic),
          { id: 'sending', role: 'user', content: text.trim(), status: 'pending', optimistic: true },
        ]);
        setDraft('');
      }
      const { data } = retryId
        ? await api.post(`${endpoint}/${conversation.id}/messages/${retryId}/retry`, {}, { timeout: 65000 })
        : await api.post(`${endpoint}/${conversation.id}/messages`, pending.current, { timeout: 65000 });
      const reply = data.messages.findLast((m) => m.role === 'assistant');
      if (
        reply &&
        !messages.some((m) => m.id === reply.id) &&
        !window.matchMedia('(prefers-reduced-motion: reduce)').matches
      )
        setRevealId(reply.id);
      setMessages(data.messages);
      setSelected(data.conversation);
      setOlder(data.messages.length === 50);
      pending.current = null;
    } catch (e) {
      setError(errorMessage(e));
      if (conversation) {
        try {
          const { data } = await api.get(`${endpoint}/${conversation.id}`);
          setMessages(data.messages);
          setSelected(data.conversation);
          if (
            pending.current &&
            !data.messages.some((m) => m.role === 'user' && m.content === pending.current.content)
          )
            setDraft(pending.current.content);
        } catch {
          setError(
            'The connection was lost. Reopen this conversation to check whether your message was saved before retrying.',
          );
        }
      } else setDraft(text);
    } finally {
      await loadList();
      sending.current = false;
      setBusy(false);
      input.current?.focus();
    }
  }
  async function mutate(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      if (dialog === 'rename') {
        const { data } = await api.patch(`${endpoint}/${selected.id}`, { title: title.trim() });
        setSelected(data);
      } else if (dialog === 'delete') {
        await api.delete(`${endpoint}/${selected.id}`);
        newConversation();
      } else {
        await api.delete(`${endpoint}/${selected.id}/messages`);
        setRevealId(null);
        setMessages([]);
        setOlder(false);
        pending.current = null;
      }
      setDialog(null);
      await loadList();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  async function loadOlder() {
    const version = generation.current;
    setLoading(true);
    try {
      const { data } = await api.get(`${endpoint}/${selected.id}`, { params: { before: messages[0].id } });
      if (version !== generation.current) return;
      loadingOlder.current = true;
      setMessages((previous) => [...data.messages, ...previous]);
      setOlder(data.messages.length === 50);
    } catch (e) {
      if (version === generation.current) setError(errorMessage(e));
    } finally {
      if (version === generation.current) setLoading(false);
    }
  }
  const empty = messages.length === 0;
  return (
    <section className="ai-workspace" aria-label="AI Business Analyst">
      <aside className={`ai-history ${historyOpen ? 'is-open' : ''}`} aria-label="Conversation history">
        <div className="ai-history-heading">
          <strong>AI Assistant</strong>
          <button
            className="ai-history-close"
            aria-label="Close history"
            onClick={() => setHistoryOpen(false)}
          >
            <X size={18} />
          </button>
        </div>
        <button className="ai-new" onClick={newConversation} disabled={busy}>
          <SquarePen size={17} />
          New conversation
        </button>
        <div className="ai-recents-label">Recent conversations</div>
        <div className="ai-recents">
          {listError && (
            <div className="ai-list-error" role="alert">
              <p>{listError}</p>
              <button onClick={() => loadList()}>Reload history</button>
            </div>
          )}
          {!loading && !conversations.length && !listError && (
            <p className="ai-history-empty">Your conversations will appear here.</p>
          )}
          {conversations.map((c) => (
            <button
              key={c.id}
              className={selected?.id === c.id ? 'is-active' : ''}
              aria-current={selected?.id === c.id ? 'true' : undefined}
              disabled={busy}
              onClick={() => openConversation(c)}
              title={c.title}
            >
              <MessageSquareText size={15} />
              <span>{c.title}</span>
            </button>
          ))}
          {more && (
            <button onClick={() => loadList(page + 1)} disabled={busy}>
              Load more conversations
              <ChevronDown size={14} />
            </button>
          )}
        </div>
        <p className="ai-history-note">
          <Check size={14} />
          History saved to your account
        </p>
      </aside>
      {historyOpen && (
        <button
          className="ai-history-backdrop"
          aria-label="Dismiss history"
          onClick={() => setHistoryOpen(false)}
        />
      )}
      <div className="ai-chat">
        <header className="ai-chat-header">
          <button
            className="ai-history-toggle"
            aria-label="Show conversation history"
            onClick={() => setHistoryOpen(true)}
          >
            <History size={19} />
          </button>
          <div>
            <h1>{selected?.title || 'NOVARA Analyst'}</h1>
            <span>Business insights · Read-only</span>
          </div>
          {selected && (
            <div className="ai-chat-actions">
              <button
                aria-label="Rename conversation"
                title="Rename conversation"
                disabled={busy || loading}
                onClick={() => {
                  setTitle(selected.title);
                  setDialog('rename');
                }}
              >
                <Pencil size={16} />
              </button>
              <button
                aria-label="Clear conversation"
                title="Clear conversation"
                disabled={busy || loading || empty}
                onClick={() => setDialog('clear')}
              >
                <RotateCcw size={16} />
              </button>
              <button
                aria-label="Delete conversation"
                title="Delete conversation"
                disabled={busy || loading}
                onClick={() => setDialog('delete')}
              >
                <Trash2 size={16} />
              </button>
            </div>
          )}
        </header>
        <div className={`ai-chat-body ${empty ? 'is-empty' : ''}`}>
          {empty && !loading && (
            <div className="ai-welcome">
              <h2>How can I help, {user.name.split(' ')[0]}?</h2>
              <p>Let’s take a closer look at your store.</p>
            </div>
          )}
          {loading && (
            <div className="ai-loading" role="status">
              Loading conversation…
            </div>
          )}
          {!empty && (
            <div
              className="ai-messages"
              ref={messageList}
              role="log"
              aria-label="Conversation messages"
              aria-live="polite"
              aria-busy={revealId !== null}
              onScroll={(e) => {
                const list = e.currentTarget;
                followBottom.current = list.scrollHeight - list.scrollTop - list.clientHeight < 80;
              }}
            >
              {older && (
                <button className="ai-older" onClick={loadOlder} disabled={loading || busy}>
                  Load earlier messages
                </button>
              )}
              {messages.map((m) => (
                <article
                  key={m.id}
                  className={`ai-message ai-message-${m.role}`}
                  aria-label={m.role === 'user' ? 'Your message' : 'Analyst response'}
                >
                  {m.role === 'assistant' && (
                    <span className="ai-author">
                      <MessageSquareText size={17} />
                      NOVARA Analyst
                    </span>
                  )}
                  <div className="ai-message-content">
                    {m.role === 'assistant' ? (
                      <Answer
                        content={m.content}
                        animate={m.id === revealId}
                        onProgress={followReply}
                        onComplete={finishReveal}
                      />
                    ) : (
                      <p>{m.content}</p>
                    )}
                  </div>
                  {m.createdAt && (
                    <time dateTime={m.createdAt}>
                      {new Intl.DateTimeFormat('en', {
                        hour: 'numeric',
                        minute: '2-digit',
                        month: 'short',
                        day: 'numeric',
                      }).format(new Date(m.createdAt))}
                    </time>
                  )}
                  {m.role === 'user' &&
                    !m.optimistic &&
                    m.status !== 'completed' &&
                    !busy &&
                    m.id === messages.findLast((message) => message.role === 'user')?.id && (
                      <div className="ai-retry">
                        <span>{m.error || 'An answer was not completed. Your message is saved.'}</span>
                        <button onClick={() => send('', m.id)}>
                          <RotateCcw size={14} />
                          Retry answer
                        </button>
                      </div>
                    )}
                </article>
              ))}
              {busy && (
                <div className="ai-thinking" role="status">
                  <span className="ai-thinking-dots">
                    <i />
                    <i />
                    <i />
                  </span>
                  Checking your store data…
                </div>
              )}
              <div ref={end} />
            </div>
          )}
          <div className="ai-composer-area">
            {error && (
              <div className="ai-error" role="alert">
                <span>{error}</span>
                <button aria-label="Dismiss error" onClick={() => setError('')}>
                  <X size={16} />
                </button>
              </div>
            )}
            <form
              className="ai-composer"
              onSubmit={(e) => {
                e.preventDefault();
                send();
              }}
            >
              <button
                type="button"
                className="ai-compose-new"
                aria-label="Start new conversation"
                title="New conversation"
                onClick={newConversation}
                disabled={busy}
              >
                <Plus size={20} />
              </button>
              <textarea
                ref={input}
                aria-label="Ask NOVARA Analyst"
                placeholder="Ask about your store"
                value={draft}
                maxLength={2000}
                rows={1}
                disabled={busy || loading}
                onChange={(e) => setDraft(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault();
                    send();
                  }
                }}
              />
              <button
                className="ai-send"
                aria-label="Send message"
                disabled={busy || loading || !draft.trim()}
              >
                <ArrowUp size={20} />
              </button>
            </form>
            <div className="ai-composer-meta">
              <label>
                Analytics period{' '}
                <select
                  aria-label="Analytics period"
                  value={days}
                  disabled={busy}
                  onChange={(e) => setDays(Number(e.target.value))}
                >
                  <option value={7}>7 days</option>
                  <option value={30}>30 days</option>
                  <option value={90}>90 days</option>
                  <option value={365}>365 days</option>
                </select>
              </label>
              <span>Check important insights against your reports.</span>
            </div>
            {empty && !loading && (
              <div className="ai-starters" aria-label="Suggested questions">
                {starters.map((q) => (
                  <button key={q} disabled={busy} onClick={() => send(q)}>
                    {q}
                  </button>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
      {dialog && (
        <Modal
          title={
            dialog === 'rename'
              ? 'Rename conversation'
              : dialog === 'delete'
                ? 'Delete conversation?'
                : 'Clear conversation?'
          }
          onClose={() => !busy && setDialog(null)}
        >
          <form onSubmit={mutate}>
            {dialog === 'rename' ? (
              <label>
                Conversation name
                <input
                  autoFocus
                  aria-label="Conversation name"
                  maxLength={120}
                  required
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                />
              </label>
            ) : (
              <p>
                {dialog === 'delete'
                  ? 'This conversation and all its messages will be permanently deleted.'
                  : 'All messages in this conversation will be permanently deleted.'}
              </p>
            )}
            {error && <p role="alert">{error}</p>}
            <div className="ai-dialog-actions">
              <button type="button" disabled={busy} onClick={() => setDialog(null)}>
                Cancel
              </button>
              <button className="primary" disabled={busy || (dialog === 'rename' && !title.trim())}>
                {dialog === 'rename'
                  ? 'Save name'
                  : dialog === 'delete'
                    ? 'Delete permanently'
                    : 'Clear messages'}
              </button>
            </div>
          </form>
        </Modal>
      )}
    </section>
  );
}
