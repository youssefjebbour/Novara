"""Assistant integration against the isolated MySQL-backed test stack only.
Live Groq calls are limited to the separate browser test; these tests exercise failure persistence.
"""
import json, unittest, uuid, subprocess
from api_integration import http, ENV, sql as commerce_sql

BASE='/api/admin/assistant/conversations'
def sql(query):
 return commerce_sql(query, 'novara_assistant')

class AssistantIntegrationTest(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  cls.tokens={}
  for role in ['admin','manager','staff','customer']:
   s,d,_=http('/api/auth/login','POST',{'email':role+'@novara.demo','password':ENV['DEMO_PASSWORD']})
   assert s==200
   cls.tokens[role]=d['accessToken']
  s,d,_=http('/api/admin/users','POST',{'name':'Assistant ownership test','email':uuid.uuid4().hex+'@test.invalid','password':'AssistantTest!2026','role':'ADMIN'},cls.tokens['admin'])
  assert s==201,(s,d)
  cls.other_user=d
  s,d,_=http('/api/auth/login','POST',{'email':d['email'],'password':'AssistantTest!2026'})
  assert s==200
  cls.other=d['accessToken']
 @classmethod
 def tearDownClass(cls):
  http('/api/admin/users/'+str(cls.other_user['id']),'PATCH',{'role':'ADMIN','active':False},cls.tokens['admin'])
 def setUp(self):
  s,self.chat,_=http(BASE,'POST',token=self.tokens['admin']);self.assertEqual(201,s)
 def tearDown(self):
  http(BASE+'/'+self.chat['id'],'DELETE',token=self.tokens['admin'])
 def test_unauthorized_and_all_ownership_operations(self):
  self.assertEqual(401,http(BASE)[0])
  for role in ['manager','staff','customer']:
   self.assertEqual(403,http(BASE,token=self.tokens[role])[0])
   self.assertEqual(403,http(BASE,'POST',token=self.tokens[role])[0])
  path=BASE+'/'+self.chat['id']
  for method,suffix,data in [('GET','',None),('PATCH','',{'title':'Stolen'}),('DELETE','',None),('DELETE','/messages',None),('POST','/messages',{'content':'Stolen','requestId':str(uuid.uuid4()),'days':30}),('POST','/messages/1/retry',{})]:
   self.assertEqual(404,http(path+suffix,method,data,self.other)[0],(method,suffix))
  self.assertNotIn(self.chat['id'],[c['id'] for c in http(BASE,token=self.other)[1]])
 def test_rename_clear_delete_and_database_storage(self):
  path=BASE+'/'+self.chat['id']; t=self.tokens['admin']
  self.assertEqual(200,http(path,'PATCH',{'title':'Saved analysis'},t)[0])
  self.assertEqual('Saved analysis',http(path,token=t)[1]['conversation']['title'])
  self.assertEqual('Saved analysis',sql("SELECT title FROM assistant_conversations WHERE id='"+self.chat['id']+"'"))
  self.assertEqual(204,http(path+'/messages','DELETE',token=t)[0])
  self.assertEqual([],http(path,token=t)[1]['messages'])
  self.assertEqual(204,http(path,'DELETE',token=t)[0])
  self.assertEqual(404,http(path,token=t)[0])
  self.assertEqual('0',sql("SELECT COUNT(*) FROM assistant_messages WHERE conversation_id='"+self.chat['id']+"'"))
 def test_validation(self):
  path=BASE+'/'+self.chat['id']+'/messages'
  for content,days in [('',30),('x'*2001,30),('valid',0),('valid',366)]:
   self.assertEqual(400,http(path,'POST',{'content':content,'requestId':str(uuid.uuid4()),'days':days},self.tokens['admin'])[0])
  self.assertEqual([],http(BASE+'/'+self.chat['id'],token=self.tokens['admin'])[1]['messages'])
 def test_history_pagination_and_ownership_survive_new_login(self):
  cid=self.chat['id']; path=BASE+'/'+cid; t=self.tokens['admin']
  # Database fixtures exercise pagination without spending provider tokens.
  values=','.join("('%s','%s','user','Pagination message %d','completed',30,UTC_TIMESTAMP(6))"%(cid,uuid.uuid4(),i) for i in range(55))
  sql('INSERT INTO assistant_messages(conversation_id,request_id,role,content,status,days,created_at) VALUES '+values)
  s,d,_=http(path,token=t);self.assertEqual(50,len(d['messages']))
  before=d['messages'][0]['id'];s,d,_=http(path+'?before='+str(before),token=t);self.assertEqual(5,len(d['messages']))
  s,login,_=http('/api/auth/login','POST',{'email':'admin@novara.demo','password':ENV['DEMO_PASSWORD']})
  self.assertEqual(50,len(http(path,token=login['accessToken'])[1]['messages']))
  self.assertEqual(204,http(path+'/messages','DELETE',token=login['accessToken'])[0])
  self.assertEqual('0',sql("SELECT COUNT(*) FROM assistant_messages WHERE conversation_id='"+cid+"'"))

if __name__=='__main__':unittest.main()
