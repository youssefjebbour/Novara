import React,{useState} from 'react';
import {useNavigate} from 'react-router-dom';
import {useCart} from './CartContext';
import {useApi} from '../../shared/hooks';
import {api,errorMessage,money} from '../../shared/api';
import {DataState,Empty,ErrorMessage,PageHeader} from '../../shared/UI';
export default function SavedCart(){const query=useApi('/cart'),{restore}=useCart(),navigate=useNavigate(),[error,setError]=useState('');return <div className="commerce-page"><PageHeader title="Saved shopping bag" description="Restore your latest saved bag on this device."/><ErrorMessage message={error}/><DataState query={query}>{c=>c.items?.length?<section className="panel commerce-panel"><p>{c.items.length} products · {money(c.value)}</p><button onClick={async()=>{try{await api.post('/cart/restore');restore(c.items);navigate('/cart');}catch(e){setError(errorMessage(e));}}}>Restore bag</button></section>:<Empty title="No saved bag" text="Products you add while signed in will be saved here."/>}</DataState></div>}
