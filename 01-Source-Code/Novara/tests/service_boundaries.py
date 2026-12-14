"""Five-service boundary and outage checks, isolated novara-ms-test stack only."""
import json
import subprocess
import unittest
from api_integration import http, ENV, sql, docker, eventually, ROOT


class ServiceBoundariesTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tokens = {}
        for role in ['admin', 'manager', 'staff', 'customer']:
            s, data, _ = http('/api/auth/login', 'POST', {'email': role+'@novara.demo', 'password': ENV['DEMO_PASSWORD']})
            assert s == 200
            cls.tokens[role] = data['accessToken']

    def test_01_five_business_services_and_distinct_gateway_routes(self):
        s, data, _ = http('/nacos/v1/ns/service/list?pageNo=1&pageSize=100&namespaceId=novara-ms', base='http://127.0.0.1:28848')
        self.assertEqual(200, s)
        self.assertTrue({'novara-user','novara-product','novara-order','novara-analytics','novara-assistant','novara-gateway'}.issubset(data['doms']))
        for path, port in [('/api/admin/analytics/overview',8086),('/api/admin/assistant/conversations',8087),('/api/admin/orders',8085)]:
            s, data, headers = http(path, token=self.tokens['admin'])
            self.assertEqual(200,s,data)
            instance = next(v for k,v in headers.items() if k.lower()=='x-service-instance')
            self.assertTrue(instance.endswith(':'+str(port)), instance)
        s, _, headers = http('/api/products/best-sellers')
        self.assertEqual(200,s)
        self.assertTrue(next(v for k,v in headers.items() if k.lower()=='x-service-instance').endswith(':8086'))

    def test_02_reporting_contract_and_internal_auth(self):
        path='/api/admin/analytics/overview?days=30'
        self.assertEqual(401,http(path)[0])
        for role in ['staff','customer']:
            self.assertEqual(403,http(path,token=self.tokens[role])[0])
        self.assertEqual(200,http(path,token=self.tokens['manager'])[0])
        self.assertEqual(400,http('/api/admin/analytics/overview?days=0',token=self.tokens['admin'])[0])
        for port, route in [(28085,'/internal/orders/report?days=30'),(28085,'/internal/orders/context'),(28086,'/internal/analytics/overview?days=30')]:
            self.assertIn(http(route,base=f'http://127.0.0.1:{port}')[0], [401,403])
            self.assertEqual(404,http(route,headers={'X-Internal-Token':ENV['INTERNAL_TOKEN']})[0])
        s, overview, _ = http(path,token=self.tokens['admin'])
        self.assertEqual(200,s,overview)
        self.assertEqual(30,len(overview['series']))
        count=int(sql('SELECT COUNT(*) FROM orders WHERE created_at>=UTC_DATE()-INTERVAL 29 DAY'))
        revenue=float(sql("SELECT COALESCE(SUM(p.amount),0) FROM payments p JOIN orders o ON o.id=p.order_id WHERE p.status='PAID' AND o.created_at>=UTC_DATE()-INTERVAL 29 DAY"))
        self.assertEqual(count,overview['totalOrders'])
        self.assertAlmostEqual(revenue,overview['revenue'],places=2)

    def test_03_schema_ownership_and_migration_marker(self):
        self.assertEqual('1',sql("SELECT COUNT(*) FROM assistant_imports WHERE source='novara_order_v5'",'novara_assistant'))
        self.assertEqual('4',sql("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1 AND type='SQL'",'novara_assistant'))
        for user, key, schema, table in [('novara_assistant','ASSISTANT_DB_PASSWORD','novara_order','orders'),('novara_order','ORDER_DB_PASSWORD','novara_assistant','assistant_conversations')]:
            # Password is passed to the subprocess environment, never printed in output.
            import os
            env=os.environ.copy();env['MYSQL_PWD']=ENV[key]
            result=subprocess.run(['docker','exec','-e','MYSQL_PWD','novara-ms-test-mysql','mysql','-u'+user,'-e',f'SELECT COUNT(*) FROM {schema}.{table}'],env=env,capture_output=True,text=True)
            self.assertNotEqual(0,result.returncode)
        # Stateless Analytics has neither database credentials nor a JDBC driver dependency.
        configured=json.loads(docker('inspect','novara-ms-test-analytics'))[0]['Config']['Env']
        self.assertFalse(any(v.startswith(('DB_PASSWORD=','MYSQL_ROOT_PASSWORD=','GROQ_API_KEY=')) for v in configured))
        configured=json.loads(docker('inspect','novara-ms-test-order'))[0]['Config']['Env']
        self.assertFalse(any(v.startswith('GROQ_API_KEY=') for v in configured))

    def test_04_independent_service_outages_do_not_disable_order_management(self):
        for service, port, path in [('analytics',28086,'/api/admin/analytics/overview'),('assistant',28087,'/api/admin/assistant/conversations')]:
            print('Checking isolated outage:', service, flush=True)
            try:
                docker('stop', 'novara-ms-test-'+service)
                self.assertIn(http(path,token=self.tokens['admin'])[0],[502,503,504])
                self.assertEqual(200,http('/api/admin/orders',token=self.tokens['admin'])[0])
                self.assertEqual(200,http('/api/orders/my-orders',token=self.tokens['customer'])[0])
            finally:
                docker('start','novara-ms-test-'+service)
                eventually(lambda:http('/actuator/health',base=f'http://127.0.0.1:{port}')[0]==200,150)
                eventually(lambda:http(path,token=self.tokens['admin'])[0]==200,90)


if __name__ == '__main__':
    unittest.main()
