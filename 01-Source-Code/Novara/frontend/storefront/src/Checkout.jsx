import React, { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { CreditCard, Package, ArrowRight } from 'lucide-react';
import { useAuth } from '../../shared/Auth';
import { ErrorMessage, Field, Loading, PageHeader, Empty } from '../../shared/UI';
import { api, errorMessage, media, money } from '../../shared/api';
import { useCart, useCartProducts } from './CartContext';
import { Summary } from './Cart';
export default function Checkout() {
  const values = useCartProducts(),
    { cart, clear } = useCart(),
    { user } = useAuth(),
    navigate = useNavigate();
  const [method, setMethod] = useState('PAYPAL'),
    [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const pendingKey = `novara-checkout-${user.id}`;
  const requestRef = useRef(null);
  if (!requestRef.current) {
    try {
      requestRef.current = JSON.parse(sessionStorage.getItem(pendingKey) || 'null');
    } catch {
      sessionStorage.removeItem(pendingKey);
    }
  }
  useEffect(() => {
    let active = true;
    const reconcile = async () => {
      const pending = requestRef.current;
      if (!pending) return;
      try {
        const { data } = await api.get(`/orders/checkout-status/${pending.key}`);
        if (!active || requestRef.current?.key !== pending.key) return;
        if (data.state === 'COMPLETED') {
          sessionStorage.removeItem(pendingKey);
          requestRef.current = null;
          navigate(`/checkout/paypal?order=${data.orderId}`);
        } else if (data.state === 'FAILED') {
          sessionStorage.removeItem(pendingKey);
          requestRef.current = null;
          setError(
            data.message || 'Checkout could not be completed. You can update your details and try again.',
          );
        }
      } catch {
        /* A missing response does not establish a failed checkout. */
      }
    };
    reconcile();
    const timer = setInterval(reconcile, 3000);
    return () => {
      active = false;
      clearInterval(timer);
    };
  }, [pendingKey, navigate]);
  async function place(e) {
    e.preventDefault();
    if (busy || values.invalid) return;
    setBusy(true);
    setError('');
    const f = Object.fromEntries(new FormData(e.currentTarget));
    const request = {
      items: cart.map((i) => ({ productId: i.productId, quantity: i.quantity })),
      address: {
        recipient: f.recipient,
        phone: f.phone,
        line1: f.line1,
        line2: f.line2,
        city: f.city,
        region: f.region,
        postalCode: f.postalCode,
        country: f.country,
      },
      paymentMethod: method,
      couponCode: f.couponCode || null,
    };
    const signature = JSON.stringify(request);
    if (requestRef.current?.signature !== signature) {
      if (requestRef.current?.uncertain) {
        setError(
          'Your earlier checkout is still being resolved. Check order history or retry the same details before placing another order.',
        );
        setBusy(false);
        return;
      }
      requestRef.current = { signature, key: crypto.randomUUID(), uncertain: true };
    }
    sessionStorage.setItem(pendingKey, JSON.stringify(requestRef.current));
    try {
      const { data } = await api.post('/orders', { ...request, idempotencyKey: requestRef.current.key });
      sessionStorage.removeItem(pendingKey);
      requestRef.current = null;
      navigate(`/checkout/paypal?order=${data.id}`);
    } catch (e) {
      if ([400, 401, 403, 404].includes(e.response?.status)) {
        sessionStorage.removeItem(pendingKey);
        requestRef.current = null;
      }
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  if (values.loading) return <Loading />;
  if (!cart.length)
    return (
      <div className="store-container inner-page">
        <Empty
          title="Your bag is empty"
          text="Choose something for your setup before checking out."
          action={
            <Link className="button primary" to="/products">
              Browse products
            </Link>
          }
        />
      </div>
    );
  return (
    <div className="store-container inner-page checkout">
      <div className="breadcrumbs">
        <Link to="/cart">Shopping bag</Link>
        <span>/</span>
        <span>Checkout</span>
      </div>
      <PageHeader title="Make it yours." description="A few details, and we’ll take it from here." />
      <ErrorMessage message={values.error || error} />
      {values.invalid && (
        <ErrorMessage message="Some items are no longer available in the requested quantity. Return to your bag to update them." />
      )}
      <form onSubmit={place} className="two-col">
        <div className="stack">
          <section className="panel"><h2>Coupon</h2><Field label="Coupon code (optional)" name="couponCode" maxLength={40}/><p className="muted">Eligibility and discount are calculated by NOVARA when you place the order.</p></section>
          <section className="panel">
            <h2>Your information</h2>
            <p className="muted">
              Signed in as <strong>{user.email}</strong>
            </p>
            <Field
              label="Recipient name"
              name="recipient"
              defaultValue={user.name}
              autoComplete="name"
              required
              maxLength={100}
            />
            <Field
              label="Phone number"
              name="phone"
              type="tel"
              defaultValue={user.phone || ''}
              autoComplete="tel"
              required
              maxLength={30}
            />
          </section>
          <section className="panel">
            <h2>Where should we send it?</h2>
            <Field
              label="Street address"
              name="line1"
              autoComplete="address-line1"
              required
              maxLength={255}
            />
            <Field
              label="Apartment, suite, etc. (optional)"
              name="line2"
              autoComplete="address-line2"
              maxLength={100}
            />
            <div className="form-grid">
              <Field label="City" name="city" autoComplete="address-level2" required maxLength={100} />
              <Field
                label="State / region"
                name="region"
                autoComplete="address-level1"
                required
                maxLength={100}
              />
              <Field
                label="Postal code"
                name="postalCode"
                autoComplete="postal-code"
                required
                maxLength={20}
              />
              <Field
                label="Country"
                name="country"
                autoComplete="country-name"
                defaultValue="United States"
                required
                maxLength={80}
              />
            </div>
          </section>
          <section className="panel">
            <h2>Payment method</h2>
            <div className="payment-choice selected">
              <CreditCard size={21} />
              <div><strong>PayPal</strong><p>Approve your payment securely on PayPal. Your order is paid only after PayPal confirms it.</p></div>
            </div>
            <p className="muted small">PayPal Sandbox: use a sandbox buyer account. No real money is transferred.</p>
          </section>
        </div>
        <div className="checkout-summary">
          <Summary values={values}>
            <div className="checkout-items">
              {values.items
                .filter((i) => i.product)
                .map((i) => (
                  <div key={i.productId}>
                    <img src={media(i.product.images[0])} alt={i.product.name} />
                    <span>
                      {i.product.name}
                      <small>Qty {i.quantity}</small>
                    </span>
                    <strong>{money(i.product.price * i.quantity)}</strong>
                  </div>
                ))}
            </div>
            <button
              className="primary full"
              type="submit"
              disabled={busy || values.invalid || !!values.error}
            >
              {busy ? 'Placing your order…' : 'Continue with PayPal'}
              <ArrowRight size={16} />
            </button>
          </Summary>
          <p className="checkout-terms">
            Your total, including eligible discounts and shipping, is confirmed by NOVARA before PayPal approval.
          </p>
        </div>
      </form>
    </div>
  );
}
