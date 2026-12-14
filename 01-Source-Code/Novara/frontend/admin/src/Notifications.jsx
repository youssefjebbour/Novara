import React, { useState } from 'react';
import { useAuth } from '../../shared/Auth';
import { useApi } from '../../shared/hooks';
import { api, errorMessage, dateTime, label } from '../../shared/api';
import { DataState, Empty, ErrorMessage, Field, PageHeader, Status, useToast } from '../../shared/UI';
export default function Notifications() {
  const { user } = useAuth(),
    [status, setStatus] = useState(''),
    query = useApi('/admin/notifications', status ? { status } : {}),
    [busy, setBusy] = useState(null),
    [error, setError] = useState(''),
    toast = useToast();
  async function retry(id) {
    setBusy(id);
    setError('');
    try {
      await api.post(`/admin/notifications/${id}/retry`);
      query.reload();
      toast('Notification queued for retry');
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(null);
    }
  }
  return (
    <div className="commerce-page">
      <PageHeader
        title="Email notifications"
        description="Automatic emails for orders, payments, deliveries, returns, support tickets, and abandoned shopping bags."
      >
        <button onClick={query.reload}>Refresh</button>
      </PageHeader>
      <ErrorMessage message={error} />
      <Field label="Delivery status">
        <select value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          {['PENDING', 'SENDING', 'RETRY', 'SENT', 'FAILED', 'SKIPPED'].map((s) => (
            <option key={s} value={s}>
              {label(s)}
            </option>
          ))}
        </select>
      </Field>
      <DataState query={query}>
        {(data) => (
          <>
            <p className="notice">
              {data.configuration.enabled ? 'Delivery enabled' : 'Delivery paused'} ·{' '}
              {data.configuration.configured ? 'Gmail OAuth configured' : 'Gmail OAuth not configured'} ·{' '}
              {data.configuration.live
                ? 'Live recipients'
                : `Controlled recipient: ${data.configuration.testRecipient || 'not set'}`}
            </p>
            {data.content.length ? (
              <div className="stack">
                {data.content.map((n) => (
                  <article className="panel commerce-panel" key={n.id}>
                    <div className="commerce-row">
                      <strong>
                        #{n.id} · {label(n.type)}
                      </strong>
                      <Status value={n.status} />
                    </div>
                    <p>
                      {n.recipient || 'Customer email resolved at delivery'}{n.order_id ? ` · Order #${n.order_id}` : ''} · {dateTime(n.created_at)}
                    </p>
                    <p>{n.note}</p>
                    <p>
                      Attempts: {n.attempts}
                      {n.delivered_to ? ` · Delivered to ${n.delivered_to}` : ''}
                    </p>
                    {n.error && <p>{n.error}</p>}
                    {n.status === 'FAILED' && user.role === 'ADMIN' && (
                      <button disabled={busy === n.id} onClick={() => retry(n.id)}>
                        Retry delivery
                      </button>
                    )}
                  </article>
                ))}
              </div>
            ) : (
              <Empty
                title="No notifications"
                text="New business events create notification records automatically."
              />
            )}
          </>
        )}
      </DataState>
    </div>
  );
}
