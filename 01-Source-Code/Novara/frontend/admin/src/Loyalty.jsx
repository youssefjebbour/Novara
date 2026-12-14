import React from 'react';
import {useApi} from '../../shared/hooks';
import {DataState,Empty,PageHeader} from '../../shared/UI';
export default function Loyalty(){const query=useApi('/admin/loyalty');return <div className="commerce-page"><PageHeader title="Loyalty program" description="Customer points earned, redeemed, and adjusted for refunds."/><DataState query={query}>{rows=>rows.length?<section className="panel commerce-panel">{rows.map(a=><p key={a.customer_id}>Customer #{a.customer_id} · {a.balance} available points · {a.lifetime_points} lifetime points</p>)}</section>:<Empty title="No loyalty accounts yet" text="Accounts are created when customers earn or view points."/>}</DataState></div>}
