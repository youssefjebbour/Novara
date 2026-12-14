"""Real MySQL/Nacos/Feign/Redis integration; ONLY the isolated novara-ms-test stack.
Run: python -m unittest tests.api_integration -v
"""
import json,os,time,uuid,unittest,subprocess,concurrent.futures,hashlib
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.error import HTTPError
from urllib.parse import urlencode

ROOT=Path(__file__).resolve().parents[1]
ENV=dict(line.split('=',1) for line in (ROOT/'.env.test').read_text().splitlines() if line and not line.startswith('#'))
BASE='http://127.0.0.1:28080'
def http(path,method='GET',data=None,token=None,base=BASE,headers=None):
 h=dict(headers or {})
 if token:h['Authorization']='Bearer '+token
 if data is not None:h['Content-Type']='application/json';data=json.dumps(data).encode()
 try:
  with urlopen(Request(base+path,data=data,headers=h,method=method),timeout=25) as r:
   body=r.read();return r.status,json.loads(body) if body else None,dict(r.headers)
 except HTTPError as e:
  body=e.read()
  try:body=json.loads(body)
  except Exception:body=body.decode()
  result=(e.code,body,dict(e.headers));e.close();return result
def internal(path,method='GET',data=None,instance=1):
 return http('/internal/products'+path,method,data,base=f'http://127.0.0.1:{28082+instance}',headers={'X-Internal-Token':ENV['INTERNAL_TOKEN']})
def docker(*args):
 return subprocess.run(['docker',*args],cwd=ROOT,capture_output=True,text=True,check=True).stdout.strip()
def sql(query,schema='novara_order'):
 return subprocess.run(['docker','exec','-i','novara-ms-test-mysql','sh','-c',f'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N -B {schema}'],input=query,capture_output=True,text=True,check=True).stdout.strip()
def eventually(fn,timeout=45):
 deadline=time.monotonic()+timeout
 while time.monotonic()<deadline:
  try:
   value=fn()
   if value:return value
  except Exception:pass
  time.sleep(.7)
 raise AssertionError('Condition did not become true before timeout')
ADDRESS={'recipient':'Integration Buyer','phone':'4155550100','line1':'120 Test Street','line2':'','city':'San Francisco','region':'California','postalCode':'94103','country':'United States'}
def checkout(product,quantity=1,method='CARD',simulation='SUCCESS',key=None):
 return {'items':[{'productId':product,'quantity':quantity}],'address':ADDRESS,'paymentMethod':method,'simulation':simulation,'idempotencyKey':key or str(uuid.uuid4())}

class DistributedCommerceTest(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  eventually(lambda:http('/actuator/health')[0]==200,60)
  cls.tokens={}
  for role in ['admin','manager','staff','customer']:
   status,data,_=http('/api/auth/login','POST',{'email':role+'@novara.demo','password':ENV['DEMO_PASSWORD']})
   assert status==200,(status,data)
   cls.tokens[role]=data['accessToken']
  cls.evidence=[]
 @classmethod
 def tearDownClass(cls):
  path=ROOT/'.runtime/integration-evidence.json';path.parent.mkdir(exist_ok=True);path.write_text(json.dumps(cls.evidence,indent=2,default=str))
 def new_product(self,stock=20,price='29.00'):
  data={'sku':'TEST-'+uuid.uuid4().hex[:12],'name':'Integration product','description':'Isolated test item','price':price,'compareAtPrice':None,'categoryId':1,'active':True,'featured':False,'specifications':'Test: isolated','images':['/media/catalog/nv-mon-27-0.jpg']}
  status,p,_=http('/api/admin/products','POST',data,self.tokens['admin']);self.assertEqual(201,status,p)
  if stock:
   status,_,_=http('/api/admin/inventory/adjustments','POST',{'productId':p['id'],'delta':stock,'reason':'Isolated test opening stock'},self.tokens['admin']);self.assertEqual(200,status)
  return p['id']
 def stock(self,p):return http('/api/products/'+str(p))[1]['stock']
 def order(self,p,**kwargs):
  r=checkout(p,**kwargs);s,o,_=http('/api/orders','POST',r,self.tokens['customer']);self.assertEqual(201,s,o);return o,r
 def test_01_discovery_routes_instances_and_isolation(self):
  status,data,_=http('/nacos/v1/ns/service/list?pageNo=1&pageSize=100&namespaceId=novara-ms',base='http://127.0.0.1:28848');self.assertEqual(200,status)
  self.assertTrue({'novara-user','novara-product','novara-order','novara-analytics','novara-assistant','novara-gateway'}.issubset(set(data['doms'])))
  seen=set()
  for _ in range(16):
   s,p,h=http('/api/products/1');self.assertEqual(200,s,p);seen.add(h.get('X-Service-Instance') or h.get('x-service-instance'))
  self.assertEqual(2,len(seen),seen)
  self.assertTrue(any(':8083' in x for x in seen));self.assertTrue(any(':8084' in x for x in seen))
  self.assertEqual(404,http('/internal/products/low-stock')[0])
  self.assertEqual(401,http('/internal/products/low-stock',base='http://127.0.0.1:28083')[0])
  self.evidence.append({'check':'Nacos discovery and real load balancing','services':data['doms'],'productInstances':sorted(seen)})
 def test_02_auth_roles_ownership_and_rotation(self):
  self.assertEqual(401,http('/api/admin/orders',headers={'X-User-Id':'1','X-Role':'ADMIN','X-Internal-Token':ENV['INTERNAL_TOKEN']})[0])
  self.assertEqual(403,http('/api/admin/products',token=self.tokens['staff'])[0])
  self.assertEqual(403,http('/api/admin/users',token=self.tokens['manager'])[0])
  self.assertEqual(403,http('/api/admin/orders',token=self.tokens['customer'])[0])
  self.assertEqual(401,http('/api/orders/my-orders',token='invalid.jwt.signature')[0])
  s,t,_=http('/api/auth/register','POST',{'name':'Isolated buyer','email':uuid.uuid4().hex+'@test.invalid','password':'TestPassword!2026'});self.assertEqual(201,s,t)
  o,_=self.order(self.new_product());self.assertEqual(404,http('/api/orders/'+str(o['id']),token=t['accessToken'])[0])
  s,next,_=http('/api/auth/refresh','POST',{'refreshToken':t['refreshToken']});self.assertEqual(200,s,next)
  self.assertEqual(401,http('/api/me',token=t['accessToken'])[0]);self.assertEqual(401,http('/api/auth/refresh','POST',{'refreshToken':t['refreshToken']})[0])
  http('/api/auth/logout','POST',{'refreshToken':next['refreshToken']});self.assertEqual(401,http('/api/me',token=next['accessToken'])[0])
 def test_03_checkout_idempotency_and_price_authority(self):
  p=self.new_product();o,r=self.order(p);self.assertEqual('38.95',format(o['total'],'.2f'));self.assertEqual('PAID',o['payment']['status']);self.assertEqual(19,self.stock(p))
  s,again,h=http('/api/orders','POST',r,self.tokens['customer']);self.assertEqual(201,s,again);self.assertEqual(o['id'],again['id']);self.assertEqual(19,self.stock(p))
  r['items'][0]['quantity']=2;self.assertEqual(409,http('/api/orders','POST',r,self.tokens['customer'])[0])
  bad=checkout(p);bad['total']=.01;self.assertEqual(400,http('/api/orders','POST',bad,self.tokens['customer'])[0])
  self.assertEqual('1',sql(f"SELECT COUNT(*) FROM payments WHERE order_id={o['id']}"))
  self.evidence.append({'check':'Checkout aggregated response','order':o['number'],'customer':o['customer']['id'],'payment':o['payment']['status'],'total':o['total'],'correlation':h.get('X-Correlation-ID')})
 def test_04_concurrent_last_unit_never_oversells(self):
  p=self.new_product(1)
  with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
   results=list(pool.map(lambda _:http('/api/orders','POST',checkout(p),self.tokens['customer']),range(8)))
  codes=[r[0] for r in results];self.assertEqual(1,codes.count(201),results);self.assertTrue(all(c in [201,409] for c in codes),codes);self.assertEqual(0,self.stock(p))
  self.evidence.append({'check':'Eight concurrent checkouts for one unit','statuses':codes,'remainingStock':self.stock(p)})
 def test_05_reservation_release_idempotence_and_tombstones(self):
  p=self.new_product(5);key=str(uuid.uuid4());body={'requestHash':'a'*64,'items':[{'productId':p,'quantity':2}],'actorId':4,'actorName':'Test buyer'}
  self.assertEqual(200,internal('/reservations/'+key,'POST',body)[0]);self.assertEqual(200,internal('/reservations/'+key,'POST',body,instance=2)[0]);self.assertEqual(3,self.stock(p))
  self.assertEqual(200,internal('/reservations/'+key+'/finalize','POST')[0]);self.assertEqual(200,internal('/reservations/'+key+'/release','POST')[0]);self.assertEqual(200,internal('/reservations/'+key+'/release','POST',instance=2)[0]);self.assertEqual(5,self.stock(p))
  self.assertEqual(409,internal('/reservations/'+key,'POST',body)[0]);key=str(uuid.uuid4());internal('/reservations/'+key+'/release','POST');self.assertEqual(409,internal('/reservations/'+key,'POST',body)[0]);self.assertEqual(5,self.stock(p))
 def test_06_decline_retry_cancel_and_exact_restoration(self):
  p=self.new_product(4);o,_=self.order(p,simulation='DECLINE');self.assertEqual('FAILED',o['payment']['status']);self.assertEqual(4,self.stock(p))
  s,o,_=http(f"/api/orders/{o['id']}/payment",'POST',{'simulation':'SUCCESS'},self.tokens['customer']);self.assertEqual(200,s,o);self.assertEqual('PAID',o['payment']['status']);self.assertEqual(3,self.stock(p))
  self.assertEqual(409,http(f"/api/orders/{o['id']}/payment",'POST',{'simulation':'SUCCESS'},self.tokens['customer'])[0])
  for _ in range(2):
   s,c,_=http(f"/api/orders/{o['id']}/cancel",'POST',{'reason':'Test cancellation'},self.tokens['customer']);self.assertEqual(200,s,c);self.assertEqual('CANCELLED',c['status']);self.assertEqual('REFUNDED',c['payment']['status'])
  self.assertEqual(4,self.stock(p))
 def test_07_cod_fulfillment_and_staff_boundaries(self):
  p=self.new_product(2);o,_=self.order(p,method='COD');oid=o['id'];self.assertEqual('PENDING',o['payment']['status'])
  self.assertEqual(409,http(f'/api/admin/orders/{oid}/status','PATCH',{'status':'SHIPPED','note':'Invalid jump'},self.tokens['staff'])[0])
  for status in ['CONFIRMED','PROCESSING']:
   self.assertEqual(200,http(f'/api/admin/orders/{oid}/status','PATCH',{'status':status,'note':'Test fulfillment'},self.tokens['staff'])[0])
  self.assertEqual(409,http(f'/api/orders/{oid}/cancel','POST',{'reason':'Too late'},self.tokens['customer'])[0])
  self.assertEqual(403,http(f'/api/admin/orders/{oid}/cancel','POST',{'reason':'Staff denied'},self.tokens['staff'])[0])
  s,ship,_=http('/api/admin/shipments','POST',{'orderId':oid,'carrier':'NOVARA Test','estimatedDelivery':'2030-01-01'},self.tokens['staff']);self.assertEqual(201,s,ship)
  for status in ['IN_TRANSIT','DELIVERED']:self.assertEqual(200,http(f"/api/admin/shipments/{ship['id']}/status",'PATCH',{'status':status},self.tokens['staff'])[0])
  o=http('/api/orders/'+str(oid),token=self.tokens['customer'])[1];self.assertEqual('DELIVERED',o['status']);self.assertEqual('PAID',o['payment']['status']);self.assertEqual(409,http(f'/api/admin/orders/{oid}/cancel','POST',{'reason':'Too late'},self.tokens['admin'])[0])
 def test_08_atomic_multiline_failure_restores_every_item(self):
  a=self.new_product(3);b=self.new_product(0);r=checkout(a);r['items'].append({'productId':b,'quantity':1})
  self.assertEqual(409,http('/api/orders','POST',r,self.tokens['customer'])[0]);self.assertEqual(3,self.stock(a));self.assertEqual(0,self.stock(b))
 def test_09_redis_shared_hit_and_invalidation(self):
  docker('exec','novara-ms-test-redis','redis-cli','DEL','categories::SimpleKey []')
  before=docker('exec','novara-ms-test-redis','redis-cli','INFO','stats')
  self.assertEqual(200,http('/api/categories')[0]);self.assertEqual(200,http('/api/categories')[0]);after=docker('exec','novara-ms-test-redis','redis-cli','INFO','stats')
  def stat(s,k):return int(next(l.split(':')[1] for l in s.splitlines() if l.startswith(k+':')))
  self.assertGreater(stat(after,'keyspace_hits'),stat(before,'keyspace_hits'));self.assertGreater(stat(after,'keyspace_misses'),stat(before,'keyspace_misses'))
  slug='test-'+uuid.uuid4().hex[:10];s,cat,_=http('/api/admin/categories','POST',{'name':slug,'slug':slug},self.tokens['admin']);self.assertEqual(201,s,cat)
  self.assertEqual('0',docker('exec','novara-ms-test-redis','redis-cli','EXISTS','categories::SimpleKey []'))
  self.assertTrue(any(c['id']==cat['id'] for c in http('/api/categories')[1]))
  self.assertEqual(200,http(f"/api/admin/categories/{cat['id']}",'PUT',{'name':slug+' updated','slug':slug},self.tokens['admin'])[0])
  self.assertEqual('0',docker('exec','novara-ms-test-redis','redis-cli','EXISTS','categories::SimpleKey []'))
  self.assertTrue(any(c['id']==cat['id'] and c['name']==slug+' updated' for c in http('/api/categories')[1]))
  self.assertEqual(204,http(f"/api/admin/categories/{cat['id']}",'DELETE',token=self.tokens['admin'])[0])
  self.assertEqual('0',docker('exec','novara-ms-test-redis','redis-cli','EXISTS','categories::SimpleKey []'))
  self.assertFalse(any(c['id']==cat['id'] for c in http('/api/categories')[1]))
  self.assertEqual(409,http('/api/admin/categories/1','DELETE',token=self.tokens['admin'])[0])
  self.evidence.append({'check':'Redis cache','hitsBefore':stat(before,'keyspace_hits'),'hitsAfter':stat(after,'keyspace_hits'),'missesBefore':stat(before,'keyspace_misses'),'missesAfter':stat(after,'keyspace_misses'),'createUpdateDeleteInvalidationVerified':True})
 def test_10_dynamic_configuration_refresh(self):
  message='Live refresh '+uuid.uuid4().hex[:8];data=urlencode({'dataId':'novara-product.yml','group':'DEFAULT_GROUP','tenant':'novara-ms','type':'yaml','content':'demo:\n  message: '+message+'\n'}).encode()
  with urlopen(Request('http://127.0.0.1:28848/nacos/v1/cs/configs',data=data,method='POST'),timeout=10) as response:self.assertEqual(b'true',response.read())
  def refreshed():
   results=[http('/api/demo/config',token=self.tokens['admin'])[1] for _ in range(4)]
   return results if all(r.get('message')==message for r in results) and len({r['instance'] for r in results})==2 else None
  values=eventually(refreshed,40);self.evidence.append({'check':'Nacos dynamic refresh without restart','responses':values})
 def test_11_provider_outage_sentinel_and_checkout_recovery(self):
  p=self.new_product(3);r=checkout(p)
  docker('pause','novara-ms-test-product-1','novara-ms-test-product-2')
  try:
   s,result,_=http('/api/orders','POST',r,self.tokens['customer']);self.assertEqual(503,s,result)
   failures=[]
   # A statistics-bucket boundary may occur during five-second provider timeouts.
   # Observe the actual open circuit, rather than assuming the fourth call always sees it.
   for _ in range(8):
    failures.append(http('/api/demo/catalog',token=self.tokens['admin'])[1])
    if failures[-1].get('protection')=='CIRCUIT_OPEN':break
   self.assertTrue(all(x['degraded'] for x in failures));self.assertTrue(any(x.get('protection')=='CIRCUIT_OPEN' for x in failures),failures)
  finally:
   docker('unpause','novara-ms-test-product-1','novara-ms-test-product-2')
   eventually(lambda:http('/api/products/1')[0]==200,60)
  o=eventually(lambda:(lambda x:x[1] if x[0]==201 else None)(http('/api/orders','POST',r,self.tokens['customer'])),65)
  self.assertEqual('PAID',o['payment']['status']);self.assertEqual(2,self.stock(p))
  recovered=eventually(lambda:(lambda x:x if x.get('degraded') is False else None)(http('/api/demo/catalog',token=self.tokens['admin'])[1]),35)
  self.evidence.append({'check':'Real provider timeout, Sentinel circuit and recovery','checkoutDuringOutage':s,'sentinel':failures,'recovered':recovered['reason'],'order':o['number']})
 def test_12_recover_reserved_operation_after_interruption(self):
  p=self.new_product(3);r=checkout(p);rid=str(uuid.uuid4());payload=json.dumps(r,separators=(',',':'));fingerprint=hashlib.sha256(payload.encode()).hexdigest()
  reserve={'requestHash':fingerprint,'items':r['items'],'actorId':4,'actorName':'Jamie Chen'}
  self.assertEqual(200,internal('/reservations/'+rid,'POST',reserve)[0]);self.assertEqual(2,self.stock(p))
  sql(f"INSERT INTO checkout_operations(id,customer_id,idempotency_key,request_hash,request_json,state,created_at,updated_at) VALUES ('{rid}',4,'{r['idempotencyKey']}','{fingerprint}','{payload}','RESERVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
  self.assertTrue(eventually(lambda:sql(f"SELECT state FROM checkout_operations WHERE id='{rid}'")=='COMPLETED',40));self.assertEqual(2,self.stock(p));self.evidence.append({'check':'Durable reserved operation recovered by scheduler','reservation':rid})
 def test_13_compensation_recovers_and_never_double_releases(self):
  p=self.new_product(3);r=checkout(p);rid=str(uuid.uuid4());payload=json.dumps(r,separators=(',',':'));fingerprint=hashlib.sha256(payload.encode()).hexdigest()
  internal('/reservations/'+rid,'POST',{'requestHash':fingerprint,'items':r['items'],'actorId':4,'actorName':'Buyer'})
  sql(f"INSERT INTO checkout_operations(id,customer_id,idempotency_key,request_hash,request_json,state,error_status,error_message,created_at,updated_at) VALUES ('{rid}',4,'{r['idempotencyKey']}','{fingerprint}','{payload}','COMPENSATING',409,'Test validation rejection',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
  eventually(lambda:sql(f"SELECT state FROM checkout_operations WHERE id='{rid}'")=='FAILED');self.assertEqual(3,self.stock(p));internal('/reservations/'+rid+'/release','POST');self.assertEqual(3,self.stock(p))
 def test_14_remote_aggregates_and_contracts(self):
  for path in ['/api/admin/analytics/overview','/api/admin/customers/4','/api/admin/payments','/api/admin/shipments','/api/me/addresses']:
   status,data,_=http(path,token=self.tokens['admin']);self.assertEqual(200,status,(path,data))
  status,products,_=http('/api/products/best-sellers');self.assertEqual(200,status,products);self.assertIsInstance(products,list)
  status,data,_=http('/api/products');self.assertEqual({'content','page','size','totalElements','totalPages'},set(data));self.assertEqual(400,http('/api/products?size=101')[0])
 def test_15_live_role_change_deactivation_and_session_management(self):
  email=uuid.uuid4().hex+'@test.invalid';password='TestPassword!2026'
  s,u,_=http('/api/admin/users','POST',{'name':'Test team member','email':email,'password':password,'role':'STAFF'},self.tokens['admin']);self.assertEqual(201,s,u)
  s,t,_=http('/api/auth/login','POST',{'email':email,'password':password});self.assertEqual(200,s,t);token=t['accessToken']
  self.assertEqual(403,http('/api/admin/products',token=token)[0])
  self.assertEqual(200,http(f"/api/admin/users/{u['id']}",'PATCH',{'role':'MANAGER','active':True},self.tokens['admin'])[0]);self.assertEqual(200,http('/api/admin/products',token=token)[0])
  s,sessions,_=http('/api/me/sessions',token=token);self.assertEqual(200,s,sessions);self.assertEqual(1,len(sessions));self.assertTrue(sessions[0]['current'])
  self.assertEqual(404,http(f"/api/me/sessions/{sessions[0]['id']}",'DELETE',token=self.tokens['customer'])[0])
  self.assertEqual(200,http(f"/api/admin/users/{u['id']}",'PATCH',{'role':'MANAGER','active':False},self.tokens['admin'])[0]);self.assertEqual(401,http('/api/admin/products',token=token)[0])
  stored=sql(f"SELECT password_hash FROM users WHERE id={u['id']}",'novara_user');self.assertTrue(stored.startswith('$2'));self.assertNotIn(password,stored)
 def test_16_schema_credentials_cannot_cross_service_boundaries(self):
  for user,password,schema in [('novara_user','USER_DB_PASSWORD','novara_product'),('novara_product','PRODUCT_DB_PASSWORD','novara_order'),('novara_order','ORDER_DB_PASSWORD','novara_user')]:
   result=subprocess.run(['docker','exec','-e','MYSQL_PWD='+ENV[password],'novara-ms-test-mysql','mysql','-u'+user,'-N','-e','SHOW TABLES FROM '+schema],capture_output=True,text=True)
   self.assertNotEqual(0,result.returncode);self.assertIn('denied',result.stderr.lower())
 def test_17_idempotency_key_is_customer_scoped(self):
  p=self.new_product(3);r=checkout(p)
  s,o,_=http('/api/orders','POST',r,self.tokens['customer']);self.assertEqual(201,s,o)
  s,t,_=http('/api/auth/register','POST',{'name':'Second buyer','email':uuid.uuid4().hex+'@test.invalid','password':'TestPassword!2026'});self.assertEqual(201,s,t)
  s,other,_=http('/api/orders','POST',r,t['accessToken']);self.assertEqual(201,s,other);self.assertNotEqual(o['id'],other['id']);self.assertEqual(1,self.stock(p))
 def test_18_concurrent_same_key_produces_one_order(self):
  p=self.new_product(5);r=checkout(p)
  with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:results=list(pool.map(lambda _:http('/api/orders','POST',r,self.tokens['customer']),range(5)))
  self.assertTrue(all(x[0] in [201,409] for x in results),results)
  final=eventually(lambda:(lambda x:x[1] if x[0]==201 else None)(http('/api/orders','POST',r,self.tokens['customer'])));self.assertEqual(4,self.stock(p))
  self.assertEqual('1',sql(f"SELECT COUNT(*) FROM orders WHERE customer_id=4 AND idempotency_key='{r['idempotencyKey']}'"))
  self.assertEqual(200,http('/api/orders/checkout-status/'+r['idempotencyKey'],token=self.tokens['customer'])[0])
 def test_19_cancellation_timeout_recovers_without_double_release(self):
  p=self.new_product(3);o,_=self.order(p)
  docker('pause','novara-ms-test-product-1','novara-ms-test-product-2')
  try:
   s,body,_=http(f"/api/orders/{o['id']}/cancel",'POST',{'reason':'Recovery test'},self.tokens['customer']);self.assertEqual(503,s,body)
   visible=http('/api/orders/'+str(o['id']),token=self.tokens['customer'])[1];self.assertNotEqual('CANCELLED',visible['status']);self.assertTrue(visible['operationPending'])
  finally:
   docker('unpause','novara-ms-test-product-1','novara-ms-test-product-2');eventually(lambda:http('/api/products/1')[0]==200,60)
  eventually(lambda:http('/api/orders/'+str(o['id']),token=self.tokens['customer'])[1].get('status')=='CANCELLED',65)
  self.assertEqual(3,self.stock(p));self.assertEqual(200,http(f"/api/orders/{o['id']}/cancel",'POST',{'reason':'Recovery test'},self.tokens['customer'])[0]);self.assertEqual(3,self.stock(p))
 def test_20_payment_retry_timeout_never_reports_false_payment(self):
  p=self.new_product(3);o,_=self.order(p,simulation='DECLINE')
  docker('pause','novara-ms-test-product-1','novara-ms-test-product-2')
  try:
   s,body,_=http(f"/api/orders/{o['id']}/payment",'POST',{'simulation':'SUCCESS'},self.tokens['customer']);self.assertEqual(503,s,body)
   visible=http('/api/orders/'+str(o['id']),token=self.tokens['customer'])[1];self.assertEqual('FAILED',visible['payment']['status']);self.assertTrue(visible['operationPending'])
  finally:
   docker('unpause','novara-ms-test-product-1','novara-ms-test-product-2');eventually(lambda:http('/api/products/1')[0]==200,60)
  eventually(lambda:http('/api/orders/'+str(o['id']),token=self.tokens['customer'])[1].get('payment',{}).get('status')=='PAID',65);self.assertEqual(2,self.stock(p))

if __name__=='__main__':unittest.main(verbosity=2)
