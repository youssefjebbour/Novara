import React, { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { MessageCircle, X, Send, Plus } from 'lucide-react';
import { useAuth } from '../../shared/Auth';
import { api, errorMessage } from '../../shared/api';
import AIResponse from '../../shared/AIResponse';
import { translate, useLanguage } from '../../shared/i18n/store';
import './support-bubble.css';

function SupportChat({ open }) {
  const [id, setId] = useState('');
  const [messages, setMessages] = useState([]);
  const [content, setContent] = useState('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [reload, setReload] = useState(0);
  const sending = useRef(false);
  const input = useRef(null);
  const log = useRef(null);
  const language = useLanguage();

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    (async () => {
      try {
        const { data: chats } = await api.get('/ai/support/conversations');
        if (chats.length) {
          const { data } = await api.get(`/ai/support/conversations/${chats[0].id}`);
          if (active) { setId(chats[0].id); setMessages(data.messages); }
        }
      } catch (e) { if (active) setError(errorMessage(e)); }
      finally { if (active) setLoading(false); }
    })();
    return () => { active = false; };
  }, [reload]);

  useEffect(() => { if (open && !loading) input.current?.focus(); }, [open, loading]);
  useEffect(() => {
    if (open && log.current) log.current.scrollTop = log.current.scrollHeight;
  }, [open, messages, busy]);

  async function send(e) {
    e.preventDefault();
    const question = content.trim();
    if (!question || sending.current || loading) return;
    sending.current = true;
    setBusy(true); setError('');
    let chat = id;
    try {
      if (!chat) {
        chat = (await api.post('/ai/support/conversations')).data.id;
        setId(chat);
      }
      const { data } = await api.post(`/ai/support/conversations/${chat}/messages`, {
        content: question, requestId: crypto.randomUUID(),
        language: { en: 'English', ar: 'Arabic', zh: 'Chinese', fr: 'French' }[language],
      }, { timeout: 60000 });
      setMessages(data.messages); setContent('');
    } catch (e) {
      setError(errorMessage(e));
      // Recover any question/answer already saved after an uncertain response.
      if (chat) {
        try { setMessages((await api.get(`/ai/support/conversations/${chat}`)).data.messages); }
        catch { /* Keep the original error and typed question available. */ }
      }
    } finally { sending.current = false; setBusy(false); input.current?.focus(); }
  }

  return <>
    <div className="support-chat-tools">
      <button type="button" disabled={loading || busy} onClick={() => {
        setId(''); setMessages([]); setContent(''); setError(''); input.current?.focus();
      }}><Plus size={15} />New conversation</button>
      <Link to="/account/ai-support">View chat history</Link>
    </div>
    <div className="support-chat-log" ref={log} role="log" aria-label="Conversation" aria-live="polite" aria-busy={busy || loading}>
      {loading ? <p>Loading conversation…</p> : !messages.length ? <div className="support-chat-welcome">
        <h3>How can I help?</h3>
        <p>Ask about our products, your orders, or returns.</p>
      </div> : messages.map(message => <article key={message.id} className={`support-chat-message ${message.role === 'user' ? 'from-customer' : ''}`}>
        <strong>{message.role === 'user' ? 'You' : 'NOVARA AI'}</strong>
        <div translate="no" dir="auto"><AIResponse>{message.content || ''}</AIResponse></div>
        {message.error && <p>{message.error}</p>}
      </article>)}
      {busy && <p role="status">Thinking…</p>}
    </div>
    {error && <div className="support-chat-error" role="alert"><p>{error}</p><button type="button" disabled={busy || loading} onClick={() => setReload(value => value + 1)}>Reload conversation</button></div>}
    <form className="support-chat-composer" onSubmit={send}>
      <label className="support-chat-label" htmlFor="support-chat-input">Ask NOVARA</label>
      <div>
        <textarea id="support-chat-input" ref={input} rows={2} maxLength={1700} required disabled={loading || busy}
          placeholder={translate('Type your message…', language)} value={content} onChange={e => setContent(e.target.value)}
          onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); e.currentTarget.form.requestSubmit(); } }} />
        <button type="submit" aria-label="Send message" disabled={loading || busy || !content.trim()}><Send size={19} /></button>
      </div>
      <Link to="/account/support">Contact human support</Link>
    </form>
  </>;
}

export default function SupportBubble() {
  const { user } = useAuth();
  const [open, setOpen] = useState(false);
  const [visited, setVisited] = useState(false);
  const launcher = useRef(null);
  const closeButton = useRef(null);
  function close() { setOpen(false); launcher.current?.focus(); }
  useEffect(() => {
    if (!open) return;
    closeButton.current?.focus();
    const escape = e => { if (e.key === 'Escape') close(); };
    document.addEventListener('keydown', escape);
    return () => document.removeEventListener('keydown', escape);
  }, [open]);
  return <div className="support-widget">
    <section id="novara-support-chat" className="support-chat-panel" hidden={!open} role="dialog" aria-modal="false" aria-labelledby="support-chat-title">
      <header className="support-chat-header">
        <div><MessageCircle size={21} /><h2 id="support-chat-title">AI customer support</h2></div>
        <button type="button" ref={closeButton} aria-label="Close chat" onClick={close}><X size={21} /></button>
      </header>
      {user?.role === 'CUSTOMER' ? visited && <SupportChat key={user.id} open={open} /> : <div className="support-chat-welcome">
        <h3>How can I help?</h3>
        <p>Sign in to chat about products, your orders, and returns.</p>
        <Link className="button primary" to="/login" onClick={close}>Sign in</Link>
      </div>}
    </section>
    <button type="button" className="support-chat-launcher" ref={launcher} aria-label={open ? 'Close chat' : 'Open AI chat'} aria-expanded={open} aria-controls="novara-support-chat"
      onClick={() => { if (open) close(); else { setVisited(true); setOpen(true); } }}>
      {open ? <X size={24} /> : <MessageCircle size={24} />}<span>Ask NOVARA</span>
    </button>
  </div>;
}
