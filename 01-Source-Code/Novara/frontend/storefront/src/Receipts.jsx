import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { useApi } from '../../shared/hooks';
import { downloadPdf } from '../../shared/download';
import { money, errorMessage } from '../../shared/api';
import { DataState, Empty, ErrorMessage, PageHeader, useToast } from '../../shared/UI';
export default function Receipts() {
  const query = useApi('/receipts'),
    [busy, setBusy] = useState(''),
    [error, setError] = useState(''),
    toast = useToast();
  async function download(row) {
    const key = row.kind + row.sourceId;
    setBusy(key);
    setError('');
    try {
      await downloadPdf(
        row.kind === 'REFUND' ? `/returns/${row.sourceId}/receipt` : `/orders/${row.orderId}/receipt`,
        `novara-${row.kind.toLowerCase()}-${row.sourceId}.pdf`,
      );
      toast('Receipt downloaded');
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy('');
    }
  }
  return (
    <div className="commerce-page">
      <PageHeader
        title="Payment receipts"
        description="Original payment receipts and separate refund confirmations."
      />
      <ErrorMessage message={error} />
      <DataState query={query}>
        {(rows) =>
          rows.length ? (
            <div className="stack">
              {rows.map((r) => (
                <article className="panel commerce-panel commerce-row" key={r.kind + r.sourceId}>
                  <div>
                    <strong>{r.kind === 'REFUND' ? 'Refund confirmation' : 'Payment receipt'}</strong>
                    <p>
                      <Link to={`/account/orders/${r.orderId}`}>{r.orderNumber}</Link> · {r.reference}
                    </p>
                    <p>{money(r.amount)}</p>
                  </div>
                  <button disabled={!!busy} onClick={() => download(r)}>
                    {busy === r.kind + r.sourceId ? 'Downloading…' : 'Download PDF'}
                  </button>
                </article>
              ))}
            </div>
          ) : (
            <Empty title="No receipts yet" text="Your receipt becomes available when payment succeeds." />
          )
        }
      </DataState>
    </div>
  );
}
