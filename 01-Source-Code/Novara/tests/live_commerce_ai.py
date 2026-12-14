import json,unittest,uuid,re,time
from urllib.request import Request,urlopen
from api_integration import http,ENV,BASE

class LiveCommerceAI(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  cls.tokens={}
  for role in ['admin','customer']:
   status,data,_=http('/api/auth/login','POST',{'email':role+'@novara.demo','password':ENV['DEMO_PASSWORD']})
   assert status==200
   cls.tokens[role]=data['accessToken']
  cls.product=http('/api/products/10')[1]
 def run_feature(self,feature,role,content):
  time.sleep(16) # Stay below the live provider's request/token burst limits.
  path='/api/admin/assistant/conversations' if feature=='business' else '/api/ai/'+feature+'/conversations'
  status,chat,_=http(path,'POST',token=self.tokens[role]);self.assertIn(status,[200,201])
  path+='/'+chat['id']
  body={'content':content,'requestId':str(uuid.uuid4())}
  if feature=='business':body['days']=30
  else:body.update({'productId':self.product['id'] if feature in ['forecast','marketing'] else None,'tone':'Concise','language':'English'})
  with urlopen(Request(BASE+path+'/messages',data=json.dumps(body).encode(),headers={'Authorization':'Bearer '+self.tokens[role],'Content-Type':'application/json'},method='POST'),timeout=120) as response:detail=json.load(response)
  answers=[m for m in detail['messages'] if m['role']=='assistant']
  self.assertTrue(answers,detail);answer=answers[-1];self.assertEqual('completed',answer['status']);self.assertGreater(len(answer['content']),40)
  self.assertIsNone(answer.get('error'))
  normalize=lambda s: re.sub(r'[^\w]+',' ',s.lower()).strip()
  self.assertIn(normalize(self.product['name']),normalize(answer['content']))
  status,saved,_=http(path,token=self.tokens[role]);self.assertEqual(200,status);self.assertEqual(answer['content'],saved['messages'][-1]['content'])
  if feature=='marketing':
   self.assertEqual(200,http('/api/ai/marketing/drafts','POST',{'productId':self.product['id'],'title':'Live demo product copy','content':answer['content']},self.tokens[role])[0])
  other='customer' if role=='admin' else 'admin'
  self.assertIn(http(path,token=self.tokens[other])[0],[403,404])
 def test_business(self):self.run_feature('business','admin','What is the current price and stock of '+self.product['name']+'? Use its exact name and current backend values.')
 def test_forecast(self):self.run_feature('forecast','admin','Forecast demand for '+self.product['name']+' and state confidence and assumptions.')
 def test_marketing(self):self.run_feature('marketing','admin','Write a concise product description for '+self.product['name']+' using only confirmed specifications.')
 def test_recommendations(self):self.run_feature('recommendations','customer','Would you recommend '+self.product['name']+'? Include its exact name, price and product link.')
 def test_support(self):self.run_feature('support','customer','Explain '+self.product['name']+' using current catalog data and tell me how to contact human support.')

if __name__=='__main__':unittest.main(verbosity=2)
