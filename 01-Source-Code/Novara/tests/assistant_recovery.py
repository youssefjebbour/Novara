"""Isolated test-stack-only provider failure, request limits and process persistence.
Temporarily removes Groq configuration from the test Assistant container and always restores it.
"""
import os, subprocess, unittest, uuid
from api_integration import http, ENV, eventually, sql as commerce_sql

def sql(query):
 return commerce_sql(query, 'novara_assistant')

class AssistantRecoveryTest(unittest.TestCase):
 def compose_assistant(self, configured):
  env=os.environ.copy()
  if not configured:env['GROQ_API_KEY']=''
  else:env.pop('GROQ_API_KEY',None)
  result=subprocess.run(['docker','compose','--env-file','.env.test','-p','novara-ms-test','-f','compose.test.yml','up','-d','--no-deps','--force-recreate','--wait','--wait-timeout','180','assistant'],env=env,capture_output=True,text=True)
  self.assertEqual(0,result.returncode,'Test Assistant container did not become healthy')
  eventually(lambda:http('/actuator/health',base='http://127.0.0.1:28087')[0]==200,120)
 def test_failed_messages_rate_limits_idempotency_and_restart(self):
  chat=None
  try:
   self.compose_assistant(False)
   s,login,_=http('/api/auth/login','POST',{'email':'admin@novara.demo','password':ENV['DEMO_PASSWORD']});self.assertEqual(200,s)
   t=login['accessToken'];base='/api/admin/assistant/conversations'
   s,chat,_=http(base,'POST',token=t);self.assertEqual(201,s)
   path=base+'/'+chat['id'];key=str(uuid.uuid4());body={'content':'Summarize recent activity','requestId':key,'days':30}
   sql("DELETE FROM assistant_limits WHERE owner_id="+str(login['user']['id']))
   s,d,_=http(path+'/messages','POST',body,t);self.assertEqual(503,s,d)
   self.assertIn('not configured',d['message'])
   messages=http(path,token=t)[1]['messages'];self.assertEqual(1,len(messages));self.assertEqual('failed',messages[0]['status'])
   self.assertEqual(body['content'],messages[0]['content'])
   s,d,_=http(path+'/messages','POST',body,t);self.assertEqual(503,s,d)
   self.assertEqual(1,len(http(path,token=t)[1]['messages']))
   for _ in range(4):
    self.assertEqual(503,http(path+'/messages/'+str(messages[0]['id'])+'/retry','POST',{},t)[0])
   self.assertEqual(429,http(path+'/messages/'+str(messages[0]['id'])+'/retry','POST',{},t)[0])
   self.assertEqual(1,len(http(path,token=t)[1]['messages']))
   # The actual service process is replaced; MySQL history remains.
   self.compose_assistant(True)
   self.assertEqual(messages[0]['content'],http(path,token=t)[1]['messages'][0]['content'])
   sql("DELETE FROM assistant_limits WHERE owner_id="+str(login['user']['id']))
  finally:
   self.compose_assistant(True)
   if chat:http('/api/admin/assistant/conversations/'+chat['id'],'DELETE',token=t)

if __name__=='__main__':unittest.main()
