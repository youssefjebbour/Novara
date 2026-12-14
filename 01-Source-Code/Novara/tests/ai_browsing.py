"""Live catalog-browsing regression. NOVARA_ENV selects the running local stack."""
import json,os,re,unittest,uuid
from pathlib import Path
from urllib.request import Request,urlopen

class AIBrowsingTest(unittest.TestCase):
 def test_customer_support_lists_real_products_for_general_shopping(self):
  env=dict(line.split('=',1) for line in Path(os.environ.get('NOVARA_ENV','.env.test')).read_text().splitlines() if line and not line.startswith('#'))
  base='http://127.0.0.1:'+env['GATEWAY_PORT']+'/api'
  token=None
  def call(path,body=None):
   headers={'Content-Type':'application/json'}
   if token:headers['Authorization']='Bearer '+token
   with urlopen(Request(base+path,data=json.dumps(body).encode() if body is not None else None,headers=headers),timeout=90) as response:return json.load(response)
  token=call('/auth/login',{'email':'customer@novara.demo','password':env['DEMO_PASSWORD']})['accessToken']
  products=call('/products?size=100')['content']
  chat=call('/ai/support/conversations',{})
  path='/ai/support/conversations/'+chat['id']
  result=call(path+'/messages',{'content':'i wanna do some shopping show me some of your products','requestId':str(uuid.uuid4())})
  reply=result['messages'][-1]
  self.assertEqual('assistant',reply['role'])
  self.assertEqual('completed',reply['status'])
  normalize=lambda s:re.sub(r'[^\w]+',' ',s.lower()).strip()
  names=[p['name'] for p in products if p['stock']>0 and normalize(p['name']) in normalize(reply['content'])]
  self.assertGreaterEqual(len(names),3,reply['content'])
  self.assertEqual(reply['content'],call(path)['messages'][-1]['content'])
  print('Verified real catalog names: '+', '.join(names))

if __name__=='__main__':unittest.main(verbosity=2)
