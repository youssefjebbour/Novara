import React, { useState } from 'react';
import { api, errorMessage, date, money, label } from '../../shared/api';
import { useApi } from '../../shared/hooks';
import { DataState, Empty, ErrorMessage, Field, Modal, PageHeader, Status, useToast } from '../../shared/UI';

export default function Returns() {
  const [status, setStatus] = useState(''),
    query = useApi('/admin/returns', status ? { status } : {});
  const [dialog, setDialog] = useState(null),
    [note, setNote] = useState('');
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(''),
    toast = useToast();
  const open = (application, action) => {
    setDialog({ application, action });
    setNote('');
    setError('');
  };
  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      const path = '/admin/returns/' + dialog.application.id;
      const { data } = dialog.action === 'RECEIVE' ? await api.post(path+'/receive',{note}) :
        dialog.action === 'REFUND'
          ? await api.post(path + '/refund', {}, { timeout: 65000 })
          : await api.post(path + '/decision', { status: dialog.action, note });
      query.reload();
      setDialog(null);
      toast(dialog.action === 'RECEIVE' ? 'Goods accepted; inventory receipt queued' : 'Return updated: ' + label(data.status));
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="commerce-page">
      <PageHeader
        title="Returns & refunds"
        description="Review applications, record decisions, and process PayPal refunds."
      >
        <button onClick={query.reload}>Refresh</button>
      </PageHeader>
      <div className="toolbar">
        <Field label="Status">
          <select value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All applications</option>
            {['REQUESTED', 'UNDER_REVIEW', 'APPROVED', 'REFUND_PROCESSING', 'REFUND_FAILED', 'REFUNDED', 'REJECTED'].map((s) => (
              <option key={s} value={s}>
                {label(s)}
              </option>
            ))}
          </select>
        </Field>
      </div>
      <DataState query={query}>
        {(rows) =>
          rows.length ? (
            <div className="stack">
              {rows.map((r) => (
                <article className="panel commerce-panel" key={r.id}>
                  <div className="commerce-row">
                    <div>
                      <h2>Return #{r.id}</h2>
                      <p>
                        {r.orderNumber} · Customer #{r.customerId} · {date(r.createdAt)}
                      </p>
                    </div>
                    <Status value={r.status} />
                  </div>
                  <p>
                    <strong>{r.reason}</strong>
                  </p>
                  {r.explanation && <p>{r.explanation}</p>}
                  <ul>
                    {r.items.map((i, n) => (
                      <li key={n}>
                        {i.name} ({i.sku}) × {i.quantity} · {money(i.lineTotal)}
                      </li>
                    ))}
                  </ul>
                  <p>
                    Eligible refund: <strong>{money(r.refundAmount)}</strong>
                  </p>
                  {r.decisionNote && <p>Review: {r.decisionNote}</p>}
                  <p>Inventory receipt: {label(r.stockReceiptStatus)}</p>
                  <details>
                    <summary>History</summary>
                    <ol>
                      {r.history.map((h, n) => (
                        <li key={n}>
                          {label(h.status)} — {h.note} ({date(h.createdAt)})
                        </li>
                      ))}
                    </ol>
                  </details>
                  <div className="form-actions">
                    {['APPROVED','REFUND_FAILED','REFUNDED'].includes(r.status)&&r.stockReceiptStatus==='NOT_RECEIVED'&&<button onClick={()=>open(r,'RECEIVE')}>Receive & accept goods</button>}
                    {['REQUESTED', 'UNDER_REVIEW'].includes(r.status) && (
                      <>
                        {r.status === 'REQUESTED' && (
                          <button onClick={() => open(r, 'UNDER_REVIEW')}>Start review</button>
                        )}
                        <button className="danger" onClick={() => open(r, 'REJECTED')}>
                          Reject
                        </button>
                        <button className="primary" onClick={() => open(r, 'APPROVED')}>
                          Approve
                        </button>
                      </>
                    )}
                    {['APPROVED', 'REFUND_FAILED'].includes(r.status) && (
                      <button className="primary" onClick={() => open(r, 'REFUND')}>
                        Process refund
                      </button>
                    )}
                  </div>
                </article>
              ))}
            </div>
          ) : (
            <Empty
              title="No return applications"
              text="Customer applications matching this status will appear here."
            />
          )
        }
      </DataState>
      {dialog && (
        <Modal
          title={
            dialog.action === 'REFUND' ? 'Refund through PayPal?' : label(dialog.action) + ' application?'
          }
          onClose={() => !busy && setDialog(null)}
        >
          <p>
            {dialog.application.orderNumber} · {money(dialog.application.refundAmount)}
          </p>
          <ErrorMessage message={error} />
          <form onSubmit={submit}>
            {dialog.action === 'REFUND' ? (
              <p>The refund is recorded only after PayPal confirms completion.</p>
            ) : (
              <Field label="Decision note">
                <textarea value={note} onChange={(e) => setNote(e.target.value)} required maxLength={1000} />
              </Field>
            )}
            <div className="form-actions">
              <button type="button" disabled={busy} onClick={() => setDialog(null)}>
                Cancel
              </button>
              <button className="primary" disabled={busy}>
                {busy ? 'Saving…' : 'Confirm'}
              </button>
            </div>
          </form>
        </Modal>
      )}
    </div>
  );
}
