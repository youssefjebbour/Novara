import React from 'react';
import { Link } from 'react-router-dom';
import { PageHeader } from '../../shared/UI';
export default function Help() {
  return (
    <div className="store-container inner-page help-page">
      <PageHeader title="A few good things to know" description="Clear answers for a considered purchase." />
      <div className="stack">
        <section className="panel">
          <h2>Shipping & delivery</h2>
          <p>
            Standard shipping is $9.95, or free for orders of $100 or more. All amounts are in USD. This
            demonstration has no additional tax.
          </p>
          <p>
            Delivery and carrier tracking are simulated. Your account shows each order’s current stage, demo
            tracking number, and estimated delivery date once the team creates a shipment.
          </p>
          <Link className="text-button" to="/account/orders">
            Track your orders
          </Link>
        </section>
        <section className="panel">
          <h2>Cancellations & returns</h2>
          <p>
            You can cancel a pending or confirmed order in your account. Reserved inventory is restored and
            any successful PayPal payment is refunded through PayPal Sandbox.
          </p>
          <p>
            Once an order is processing, contact the store team for cancellation. Dispatched and delivered
            orders cannot be cancelled. This demonstration does not include a physical returns or warranty
            service.
          </p>
        </section>
        <section id="payments" className="panel">
          <h2>Payments, without the sensitive details</h2>
          <p>
            Choose PayPal at checkout. You will be redirected to PayPal Sandbox to approve payment.
            NOVARA confirms the payment with PayPal before marking your order paid.
          </p>
          <p>
            Use a PayPal sandbox buyer account. No real money is transferred.
            Pending payments can be resumed from the order page. Cancelled or declined payments are not marked paid.
          </p>
        </section>
        <section id="about" className="panel">
          <h2>About NOVARA</h2>
          <p>
            NOVARA is a fictional electronics retailer built around a simple idea: the right technology makes
            the everyday better. Explore a considered collection of work and listening essentials, with one
            connected system from discovery to delivery.
          </p>
          <p>
            Products, prices, people, and past orders are sample data. Product imagery is illustrative. No
            physical items will be shipped.
          </p>
        </section>
      </div>
    </div>
  );
}
