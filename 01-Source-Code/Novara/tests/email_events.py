"""Verify persisted email events against the selected local NOVARA stack (delivery stays off)."""
import json,os,subprocess,time,unittest,uuid
from datetime import date,timedelta
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.error import HTTPError

ROOT=Path(__file__).resolve().parents[1]
ENV=dict(l.split('=',1) for l in (ROOT/os.environ.get('NOVARA_ENV','.env.test')).read_text().splitlines() if l and not l.startswith('#'))
BASE='http://127.0.0.1:'+ENV['GATEWAY_PORT']+'/api'
CONTAINER='novara-ms-mysql' if os.environ.get('NOVARA_ENV')=='.env' else 'novara-ms-test-mysql'

def http(path,body=None,token=None,method=None):
 headers={'Content-Type':'application/json'}
 if token:headers['Authorization']='Bearer '+token
 with urlopen(Request(BASE+path,data=json.dumps(body).encode() if body is not None else None,headers=headers,method=method),timeout=35) as r:
  raw=r.read();return json.loads(raw) if raw else None

def sql(query):
 return subprocess.run(['docker','exec','-i',CONTAINER,'sh','-c','MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -B novara_order'],input=query,text=True,capture_output=True,check=True).stdout.strip()

class EmailEventsTest(unittest.TestCase):
 def test_actions_queue_emails_and_cart_reminder_is_not_duplicated(self):
  admin=http('/auth/login',{'email':'admin@novara.demo','password':ENV['DEMO_PASSWORD']})['accessToken']
  self.assertFalse(http('/admin/notifications',token=admin)['configuration']['enabled'],'Run with delivery disabled; this test must not email customers.')
  session=http('/auth/register',{'name':'Email event verification','email':'email-events-'+uuid.uuid4().hex[:10]+'@test.invalid','password':uuid.uuid4().hex+'Aa1!'})
  customer=session['accessToken'];uid=session['user']['id']
  ticket=http('/support',{'subject':'Email event verification','category':'Product','body':'Verify notification creation'},customer)['id']
  http('/admin/support/'+str(ticket)+'/messages',{'body':'Private internal note','internal':True},admin)
  http('/admin/support/'+str(ticket)+'/messages',{'body':'Public support reply','internal':False},admin)
  self.assertEqual('1',sql(f"SELECT COUNT(*) FROM notifications WHERE customer_id={uid} AND type='TICKET_REPLY'"))
  product=next(p for p in http('/products?size=100')['content'] if p['stock']>2)
  http('/cart',{'items':[{'productId':product['id'],'quantity':1}]},customer,'PUT')
  sql(f"UPDATE customer_carts SET updated_at=DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 2 HOUR) WHERE customer_id={uid}")
  deadline=time.monotonic()+85
  while time.monotonic()<deadline:
   if sql(f"SELECT COUNT(*) FROM notifications WHERE customer_id={uid} AND type='CART_ABANDONED'")=='1':break
   time.sleep(2)
  else:self.fail('Cart reminder was not scheduled')
  http('/cart',{'items':[]},customer,'PUT')
  self.assertEqual([],http('/cart',token=customer)['items'])
  order=http('/orders',{'items':[{'productId':product['id'],'quantity':1}],'address':{'recipient':'Email check','phone':'4155550100','line1':'120 Test Street','line2':'','city':'San Francisco','region':'California','postalCode':'94103','country':'United States'},'paymentMethod':'CARD','simulation':'SUCCESS','idempotencyKey':str(uuid.uuid4())},customer)
  for state in ['CONFIRMED','PROCESSING']:
   http('/admin/orders/'+str(order['id'])+'/status',{'status':state,'note':'Email workflow check'},admin,'PATCH')
  shipment=http('/admin/shipments',{'orderId':order['id'],'carrier':'UPS','estimatedDelivery':str(date.today()+timedelta(days=3))},admin)
  for state in ['IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERED']:
   http('/admin/shipments/'+str(shipment['id'])+'/events',{'status':state,'note':'Email workflow check'},admin)
  kinds=set(sql(f'SELECT type FROM notifications WHERE customer_id={uid}').splitlines())
  self.assertTrue({'ORDER_PENDING','PAYMENT_PAID','ORDER_SHIPPED','SHIPMENT_OUT_FOR_DELIVERY','ORDER_DELIVERED','TICKET_CREATED','TICKET_REPLY','CART_ABANDONED'}.issubset(kinds),kinds)
  self.assertEqual('1',sql(f"SELECT COUNT(*) FROM notifications WHERE customer_id={uid} AND type='CART_ABANDONED'"))
  evidence={'customerId':uid,'ticketId':ticket,'orderId':order['id'],'notificationTypes':sorted(kinds)}
  (ROOT/'.runtime/email-event-evidence.json').write_text(json.dumps(evidence),encoding='utf-8')
  print('Verified email triggers: '+', '.join(sorted(kinds)))

if __name__=='__main__':unittest.main(verbosity=2)
