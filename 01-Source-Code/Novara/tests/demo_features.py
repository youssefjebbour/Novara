import unittest,uuid,concurrent.futures
from datetime import datetime,timedelta,timezone
from api_integration import http,ENV,sql,eventually,checkout

class DemoFeatures(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  cls.tokens={}
  for role in ['admin','manager','staff','customer']:
   status,data,_=http('/api/auth/login','POST',{'email':role+'@novara.demo','password':ENV['DEMO_PASSWORD']})
   assert status==200,data
   cls.tokens[role]=data['accessToken']
 def call(self,path,method='GET',body=None,role='admin',expected=200):
  status,data,_=http('/api'+path,method,body,self.tokens[role]);self.assertEqual(expected,status,(path,data));return data
 def test_support_conversation_and_private_notes(self):
  ticket=self.call('/support','POST',{'subject':'Teacher demo support','category':'Product','body':'Please help with this product','orderId':None},'customer')
  path='/admin/support/'+str(ticket['id'])
  self.call(path+'/messages','POST',{'body':'Internal staff detail','internal':True})
  own=self.call('/support/'+str(ticket['id']),role='customer');self.assertEqual(1,len(own['messages']))
  self.call(path+'/messages','POST',{'body':'Happy to help','internal':False})
  self.assertEqual(2,len(self.call('/support/'+str(ticket['id']),role='customer')['messages']))
  self.call(path,'PATCH',{'status':'RESOLVED','priority':'HIGH','assignedTo':1})
  self.assertEqual('RESOLVED',self.call(path)['status'])
 def test_replenishment_lifecycle(self):
  self.call('/admin/replenishment/suppliers','POST',{'name':'Demo supplier '+uuid.uuid4().hex[:6],'email':'supplier@test.invalid','leadDays':5})
  data=self.call('/admin/replenishment');supplier=data['suppliers'][-1]['id']
  p=http('/api/products?size=1')[1]['content'][0];before=p['stock']
  self.call('/admin/replenishment/orders','POST',{'supplierId':supplier,'productId':p['id'],'quantity':3})
  order=self.call('/admin/replenishment')['orders'][0];path='/admin/replenishment/orders/'+str(order['id'])
  self.call(path+'/receive','POST',{'quantity':1},expected=409)
  for state in ['SUBMITTED','APPROVED','ORDERED']:self.call(path+'/status','POST',{'status':state})
  self.call(path+'/receive','POST',{'quantity':1});self.call(path+'/receive','POST',{'quantity':2})
  self.assertEqual(before+3,http('/api/products/'+str(p['id']))[1]['stock'])
  self.call(path+'/receive','POST',{'quantity':1},expected=409)
 def test_promotion_checkout_and_loyalty(self):
  p=http('/api/products?size=1')[1]['content'][0]
  code='DEMO-'+uuid.uuid4().hex[:8]
  self.call('/admin/promotions','POST',{'code':code,'name':'Demo campaign','kind':'PERCENT','value':10,'minimumCart':0,'maximumDiscount':5,'startsAt':(datetime.now(timezone.utc)-timedelta(days=1)).isoformat(),'expiresAt':(datetime.now(timezone.utc)+timedelta(days=2)).isoformat(),'globalLimit':1,'customerLimit':1,'productId':p['id'],'categoryId':None,'customerId':None,'firstOrderOnly':False,'active':True})
  request=checkout(p['id']);request['couponCode']=code
  order=self.call('/orders','POST',request,'customer',201)
  self.assertGreater(order['discount'],0);self.assertLessEqual(order['discount'],5)
  other=checkout(p['id']);other['couponCode']=code
  self.call('/orders','POST',other,'customer',409)
  account=self.call('/loyalty',role='customer');self.assertGreater(account['balance'],0)
  if account['balance']>=100:
   request={'points':100,'requestId':str(uuid.uuid4())}
   first=self.call('/loyalty/redeem','POST',request,'customer')
   second=self.call('/loyalty/redeem','POST',request,'customer');self.assertEqual(first,second)
 def test_saved_cart_and_reports(self):
  p=http('/api/products?size=1')[1]['content'][0]
  self.call('/cart','PUT',{'items':[{'productId':p['id'],'quantity':1}]},'customer')
  self.assertEqual(1,len(self.call('/cart',role='customer')['items']))
  self.call('/admin/cart-recovery');self.call('/admin/analytics/business');self.call('/admin/audit')
  self.call('/admin/replenishment',role='staff',expected=403)
  self.call('/admin/audit',role='manager',expected=403)
 def test_shipment_timeline_and_discounted_refund(self):
  p=http('/api/products?size=1')[1]['content'][0]
  code='REF-'+uuid.uuid4().hex[:8]
  self.call('/admin/promotions','POST',{'code':code,'name':'Refund discount check','kind':'PERCENT','value':10,'minimumCart':0,'maximumDiscount':None,'startsAt':(datetime.now(timezone.utc)-timedelta(days=1)).isoformat(),'expiresAt':(datetime.now(timezone.utc)+timedelta(days=2)).isoformat(),'globalLimit':1,'customerLimit':1,'productId':p['id'],'categoryId':None,'customerId':None,'firstOrderOnly':False,'active':True})
  request=checkout(p['id']);request['couponCode']=code
  order=self.call('/orders','POST',request,'customer',201)
  path='/admin/orders/'+str(order['id'])
  for state in ['CONFIRMED','PROCESSING']:self.call(path+'/status','PATCH',{'status':state,'note':'Demo shipment'})
  shipment=self.call('/admin/shipments','POST',{'orderId':order['id'],'carrier':'UPS','estimatedDelivery':(datetime.now(timezone.utc)+timedelta(days=3)).date().isoformat()},expected=201)
  sid=shipment['id']
  for state in ['PICKED_UP','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERY_FAILED','OUT_FOR_DELIVERY','DELIVERED']:
   self.call('/admin/shipments/'+str(sid)+'/events','POST',{'status':state,'note':'Teacher demo milestone'})
  timeline=self.call('/tracking/'+str(sid),role='customer');self.assertEqual(6,len(timeline['events']))
  self.assertEqual('DELIVERED',self.call('/orders/'+str(order['id']),role='customer')['status'])
  returned=self.call('/orders/'+str(order['id'])+'/returns','POST',{'reason':'DAMAGED','explanation':'Discount refund verification','items':[{'orderItemId':order['items'][0]['orderItemId'],'quantity':1}]},'customer',201)
  self.assertAlmostEqual(order['subtotal']-order['discount'],returned['refundAmount'],places=2)
  self.call('/admin/returns/'+str(returned['id'])+'/decision','POST',{'status':'APPROVED','note':'Verified'})
  result=self.call('/admin/returns/'+str(returned['id'])+'/refund','POST',{'simulation':'SUCCESS'})
  self.assertEqual('REFUNDED',result['status'])
 def test_ai_pages_api_ownership(self):
  for feature,role in [('forecast','admin'),('marketing','admin'),('recommendations','customer'),('support','customer')]:
   c=self.call('/ai/'+feature+'/conversations','POST',role=role)
   self.call('/ai/'+feature+'/conversations/'+c['id'],role=role)
   self.call('/ai/'+feature+'/conversations',role='staff',expected=403)

if __name__=='__main__':unittest.main(verbosity=2)
