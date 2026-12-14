import React, { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { api, errorMessage } from '../../shared/api';
import { ErrorMessage, PageHeader } from '../../shared/UI';
import { useCart } from './CartContext';

export default function PayPalCheckout() {
  const [params] = useSearchParams(), navigate = useNavigate(), { clear } = useCart();
  const id = params.get('order'), token = params.get('token'), cancelled = params.get('cancel') === '1';
  const [busy, setBusy] = useState(false), [message, setMessage] = useState(''), [error, setError] = useState('');
  const running = useRef(false), completed = useRef(false);
  const valid = /^\d+$/.test(id || '');
  async function accept(order) {
    if (order.payment.status === 'PAID' || order.payment.status === 'REFUNDED') {
      completed.current = true;
      clear();
      navigate(`/account/orders/${id}?placed=1`, { replace: true });
    } else if (order.payment.status === 'FAILED' || order.status === 'CANCELLED') {
      setMessage('Payment was not completed. Open your order to check its status.');
    } else setMessage('Payment is awaiting approval or confirmation from PayPal. Your order is saved.');
  }
  async function proceed() {
    if (!valid || running.current) return;
    running.current = true; setBusy(true); setError('');
    try {
      const { data } = await api.post(`/orders/${id}/paypal`, {}, { timeout: 65000 });
      if (data.status === 'COMPLETED') await check();
      else if (data.status === 'CAPTURE_REQUESTED') await check();
      else {
        const url = new URL(data.approvalUrl);
        if (url.protocol !== 'https:' || url.hostname !== 'www.sandbox.paypal.com') throw Error('Invalid PayPal approval link');
        window.location.assign(url.href);
      }
    } catch (e) { setError(errorMessage(e)); }
    finally { running.current = false; setBusy(false); }
  }
  async function check() {
    try { const { data } = await api.get(`/orders/${id}/paypal`, { timeout: 65000 }); await accept(data); }
    catch (e) { setError(errorMessage(e)); }
  }
  async function cancelOrder() {
    if (running.current) return;
    running.current = true; setBusy(true); setError('');
    try {
      await api.post(`/orders/${id}/cancel`, { reason: 'Customer cancelled PayPal checkout' }, { timeout: 65000 });
      navigate(`/account/orders/${id}`, { replace: true });
    } catch (e) { setError(errorMessage(e)); }
    finally { running.current = false; setBusy(false); }
  }
  useEffect(() => {
    if (!valid) { setError('Invalid order'); return; }
    if (cancelled) { setMessage('You left PayPal without completing checkout. You can try again or cancel this order.'); return; }
    if (!token) { proceed(); return; }
    running.current = true; setBusy(true); setMessage('Confirming your payment with PayPal…');
    api.post(`/orders/${id}/paypal/capture`, { token }, { timeout: 65000 })
      .then(({ data }) => accept(data)).catch(e => setError(errorMessage(e)))
      .finally(() => { running.current = false; setBusy(false); });
  }, [id, token, cancelled]);
  useEffect(() => {
    if (!valid || cancelled || !token) return;
    const timer = setInterval(() => { if (!running.current && !completed.current) check(); }, 10000);
    return () => clearInterval(timer);
  }, [id, token, cancelled]);
  return <div className="store-container inner-page">
    <PageHeader title="PayPal checkout" description="Secure payment through PayPal Sandbox. No real money is transferred." />
    <section className="panel stack" aria-live="polite">
      {message && <p>{message}</p>}
      <ErrorMessage message={error} />
      {busy ? <p>Contacting PayPal…</p> : valid && <div className="form-actions">
        <button className="primary" onClick={proceed}>Continue with PayPal</button>
        <button onClick={check}>Check payment status</button>
        <button onClick={cancelOrder}>Cancel order</button>
      </div>}
      {valid && <Link to={`/account/orders/${id}`}>View your order</Link>}
      <Link to="/cart">Return to shopping bag</Link>
    </section>
  </div>;
}
