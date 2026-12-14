import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, errorMessage, date, money } from '../../shared/api';
import { useApi } from '../../shared/hooks';
import { DataState, Empty, ErrorMessage, Field, PageHeader, Status, useToast } from '../../shared/UI';

export default function Returns() {
  const orders = useApi('/orders/my-orders', { size: 100 }),
    applications = useApi('/returns/my');
  const [selected, setSelected] = useState(null),
    [quantities, setQuantities] = useState({}),
    [reason, setReason] = useState(''),
    [explanation, setExplanation] = useState(''),
    [error, setError] = useState(''),
    [busy, setBusy] = useState(false),
    toast = useToast();
  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await api.post(`/orders/${selected.id}/returns`, {
        reason,
        explanation,
        items: selected.items
          .filter((x) => Number(quantities[x.orderItemId]) > 0)
          .map((x) => ({ orderItemId: x.orderItemId, quantity: Number(quantities[x.orderItemId]) })),
      });
      setSelected(null);
      setQuantities({});
      setReason('');
      setExplanation('');
      applications.reload();
      toast('Return application submitted');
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
        description="Apply for a return on an eligible paid order and follow its review and refund status."
      />
      <section className="panel commerce-panel">
        <h2>Returnable orders</h2>
        <DataState query={orders}>
          {(data) => {
            const eligible = data.content.filter(
              (o) =>
                ['DELIVERED', 'SHIPPED', 'PROCESSING'].includes(o.status) &&
                o.payment.status === 'PAID',
            );
            return eligible.length ? (
              <div className="stack">
                {eligible.map((o) => (
                  <div className="panel customer-order" key={o.id}>
                    <div>
                      <strong>{o.number}</strong>
                      <p>
                        {date(o.createdAt)} · {o.items.length} products
                      </p>
                    </div>
                    <strong>{money(o.total)}</strong>
                    <button
                      onClick={() => {
                        setSelected(o);
                        setQuantities({});
                      }}
                    >
                      Apply for return
                    </button>
                  </div>
                ))}
              </div>
            ) : (
              <Empty
                title="No eligible orders yet"
                text="Paid orders in processing, shipment, or delivered status can be selected here."
              />
            );
          }}
        </DataState>
      </section>
      <section className="panel commerce-panel">
        <h2>Your applications</h2>
        <DataState query={applications}>
          {(rows) =>
            rows.length ? (
              <div className="stack">
                {rows.map((r) => (
                  <article className="panel commerce-panel" key={r.id}>
                    <div className="commerce-row">
                      <strong>
                        Return #{r.id} · <Link to={`/account/orders/${r.orderId}`}>{r.orderNumber}</Link>
                      </strong>
                      <Status value={r.status} />
                    </div>
                    <p>
                      {r.reason} · Submitted {date(r.createdAt)}
                    </p>
                    <p>{r.items.map((i) => `${i.name} × ${i.quantity}`).join(', ')}</p>
                    <p>
                      Refund amount: <strong>{money(r.refundAmount)}</strong>
                    </p>
                    {r.decisionNote && <p>{r.decisionNote}</p>}
                    {r.status==='REFUNDED'&&<Link to="/account/receipts">Download refund confirmation</Link>}
                    <details><summary>Application history</summary><ol>{r.history.map((h,n)=><li key={n}>{h.status.replaceAll('_',' ')} · {h.note} · {date(h.createdAt)}</li>)}</ol></details>
                  </article>
                ))}
              </div>
            ) : (
              <Empty title="No return applications" text="Applications you submit will appear here." />
            )
          }
        </DataState>
      </section>
      {selected && (
        <section className="panel commerce-panel">
          <h2>Apply for {selected.number}</h2>
          <ErrorMessage message={error} />
          <form onSubmit={submit} className="stack">
            <fieldset>
              <legend>Select products and quantities</legend>
              {selected.items.map((item) => (
                <label key={item.orderItemId} className="row-between">
                  <span>
                    {item.name} · ordered {item.quantity}
                  </span>
                  <input
                    aria-label={`${item.name} return quantity`}
                    type="number"
                    min="0"
                    max={item.quantity}
                    value={quantities[item.orderItemId] || 0}
                    onChange={(e) => setQuantities({ ...quantities, [item.orderItemId]: e.target.value })}
                  />
                </label>
              ))}
            </fieldset>
            <Field
              label="Reason"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              required
              maxLength={80}
            />
            <label>
              Explanation
              <textarea
                value={explanation}
                onChange={(e) => setExplanation(e.target.value)}
                maxLength={1000}
              />
            </label>
            <div className="form-actions">
              <button type="button" onClick={() => setSelected(null)}>
                Cancel
              </button>
              <button className="primary" disabled={busy}>
                {busy ? 'Submitting…' : 'Submit application'}
              </button>
            </div>
          </form>
        </section>
      )}
    </div>
  );
}
