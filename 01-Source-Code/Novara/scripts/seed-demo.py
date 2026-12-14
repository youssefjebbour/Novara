"""Create reproducible demo orders through Gateway, never through other services' databases."""
import argparse,json,uuid,time
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.error import HTTPError
from datetime import date,timedelta
ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser();parser.add_argument('--test',action='store_true');args=parser.parse_args()
env=dict(l.split('=',1) for l in (ROOT/('.env.test' if args.test else '.env')).read_text().splitlines() if l and not l.startswith('#'))
base='http://127.0.0.1:'+env['GATEWAY_PORT']
def api(path,method='GET',data=None,token=None):
 headers={'Content-Type':'application/json'}
 if token:headers['Authorization']='Bearer '+token
 request=Request(base+'/api'+path,data=json.dumps(data).encode() if data is not None else None,headers=headers,method=method)
 with urlopen(request,timeout=30) as r:return json.loads(r.read())
def login(email):return api('/auth/login','POST',{'email':email,'password':env['DEMO_PASSWORD']})['accessToken']
admin=login('admin@novara.demo')
names=['Jamie Chen','Olivia Bennett','Noah Williams','Amelia Park','Ethan Brooks','Sofia Martinez','Lucas Taylor','Mia Thompson']
customers=[('customer@novara.demo' if i==0 else name.lower().replace(' ','.')+'@example.test',name) for i,name in enumerate(names)]
tokens={email:login(email) for email,_ in customers}
products=api('/products?size=100&sort=id,asc')['content'];ids=[p['id'] for p in products if not p['sku'].startswith(('TEST-','BROWSER-'))]
for i in range(30):
 email,name=customers[i%len(customers)]
 request={'items':[{'productId':ids[i%len(ids)],'quantity':2 if i%3==0 else 1},{'productId':10,'quantity':1}],
 'address':{'recipient':name,'phone':'+1 415 555 01'+str(i).zfill(2),'line1':str(120+i)+' Market Street','line2':'Apt '+str(i+1),'city':'San Francisco','region':'California','postalCode':'94103','country':'United States'},
 'paymentMethod':'COD' if i%5==0 else 'CARD','simulation':'DECLINE' if i==28 else 'SUCCESS','idempotencyKey':'demo-order-'+str(i)}
 order=api('/orders','POST',request,tokens[email]);oid=order['id']
 target='DELIVERED' if i<12 else 'SHIPPED' if i<15 else 'PROCESSING' if i<18 else 'CONFIRMED' if i<22 else 'PENDING'
 for state in ['CONFIRMED','PROCESSING','SHIPPED','DELIVERED']:
  current=api('/admin/orders/'+str(oid),token=admin)
  sequence=['PENDING','CONFIRMED','PROCESSING','SHIPPED','DELIVERED']
  if current['status']=='CANCELLED' or sequence.index(current['status'])>=sequence.index(target):break
  if sequence.index(state)<=sequence.index(current['status']):continue
  if state=='SHIPPED' and not current['shipment']:
   api('/admin/shipments','POST',{'orderId':oid,'carrier':'NOVARA Express','estimatedDelivery':str(date.today()+timedelta(days=3))},admin)
  api(f'/admin/orders/{oid}/status','PATCH',{'status':state,'note':'Demonstration fulfillment'},admin)
 if i==22:api(f'/admin/orders/{oid}/cancel','POST',{'reason':'Customer changed their selection'},admin)
 print(f'Demo {i+1:02d}: {order["number"]}',flush=True)
print('Demo transactions created through Gateway and the real distributed workflows.')
