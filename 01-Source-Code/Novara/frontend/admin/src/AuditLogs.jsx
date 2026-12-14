import React,{useState} from 'react';
import {useApi,useDebounce} from '../../shared/hooks';
import {dateTime} from '../../shared/api';
import {DataState,Empty,Field,PageHeader} from '../../shared/UI';
export default function AuditLogs(){const [q,setQ]=useState(''),query=useApi('/admin/audit',{q:useDebounce(q)});return <div className="commerce-page"><PageHeader title="Audit logs" description="Recorded administrative operations and their outcomes."/><Field label="Filter by resource" value={q} onChange={e=>setQ(e.target.value)}/><DataState query={query}>{rows=>rows.length?<section className="panel commerce-panel">{rows.map(r=><p key={r.id}>{dateTime(r.created_at)} · {r.actor_role} #{r.actor_id} · {r.action} {r.entity_path} · HTTP {r.result_status}</p>)}</section>:<Empty title="No matching audit entries" text="Administrative changes appear here."/>}</DataState></div>}
