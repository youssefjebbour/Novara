"""Destructive-to-test-stack-only process and persistent-storage acceptance tests."""
import concurrent.futures
import hashlib
import json
import unittest
import uuid
from urllib.request import Request, urlopen

import api_integration as integration
from api_integration import ROOT, BASE, ENV, checkout, docker, eventually, http, sql


class RuntimeRecoveryTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tokens = {}
        for role in ['admin', 'customer']:
            status, result, _ = http('/api/auth/login', 'POST', {
                'email': role + '@novara.demo', 'password': ENV['DEMO_PASSWORD']})
            assert status == 200, result
            cls.tokens[role] = result['accessToken']
        cls.evidence = []

    @classmethod
    def tearDownClass(cls):
        (ROOT / '.runtime/recovery-evidence.json').write_text(json.dumps(cls.evidence, indent=2))

    new_product = integration.DistributedCommerceTest.new_product
    stock = integration.DistributedCommerceTest.stock

    def test_01_process_crash_during_real_checkout_recovers(self):
        product = self.new_product(3)
        request = checkout(product)
        docker('pause', 'novara-ms-test-product-1', 'novara-ms-test-product-2')
        executor = concurrent.futures.ThreadPoolExecutor(max_workers=1)
        pending = executor.submit(http, '/api/orders', 'POST', request, self.tokens['customer'])
        try:
            # Wait until the real HTTP request has committed its durable operation and lease.
            operation = eventually(lambda: sql(
                "SELECT id FROM checkout_operations WHERE customer_id=4 AND idempotency_key='"
                + request['idempotencyKey'] + "' AND lease_owner IS NOT NULL"), 20)
            docker('kill', '--signal=KILL', 'novara-ms-test-order')
            self.assertNotEqual('COMPLETED', sql(
                "SELECT state FROM checkout_operations WHERE id='" + operation + "'"))
        finally:
            docker('unpause', 'novara-ms-test-product-1', 'novara-ms-test-product-2')
            docker('start', 'novara-ms-test-order')
            executor.shutdown(wait=True)
        try:
            response = pending.result()
            self.assertNotEqual(201, response[0], 'A killed operation must not report success')
        except (OSError, TimeoutError):
            pass  # Connection loss is also a valid observable crash result.
        eventually(lambda: http('/actuator/health', base='http://127.0.0.1:28085')[0] == 200, 150)
        eventually(lambda: sql("SELECT state FROM checkout_operations WHERE id='" + operation + "'") == 'COMPLETED', 100)
        status, order, _ = http('/api/orders', 'POST', request, self.tokens['customer'])
        self.assertEqual(201, status, order)
        self.assertEqual('PAID', order['payment']['status'])
        self.assertEqual(2, self.stock(product))
        self.assertEqual('1', sql("SELECT COUNT(*) FROM orders WHERE customer_id=4 AND idempotency_key='" + request['idempotencyKey'] + "'"))
        self.evidence.append({'check': 'SIGKILL during real checkout; lease expiry and automatic recovery',
                              'order': order['number'], 'remainingStock': 2, 'ordersCreated': 1})

    def test_02_shared_upload_survives_both_provider_restarts(self):
        source = (ROOT / 'backend/product-service/src/main/resources/static/media/catalog/nv-mon-27-0.jpg').read_bytes()
        boundary = 'Novara' + uuid.uuid4().hex
        data = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="test.jpg"\r\n'
                'Content-Type: image/jpeg\r\n\r\n').encode() + source + f'\r\n--{boundary}--\r\n'.encode()
        headers = {'Content-Type': 'multipart/form-data; boundary=' + boundary,
                   'Authorization': 'Bearer ' + self.tokens['admin']}
        with urlopen(Request(BASE + '/api/admin/uploads', data=data, headers=headers), timeout=25) as response:
            self.assertEqual(200, response.status)
            path = json.load(response)['url']

        def fetch(port):
            with urlopen(f'http://127.0.0.1:{port}' + path, timeout=10) as response:
                self.assertEqual(200, response.status)
                return hashlib.sha256(response.read()).hexdigest()

        digest = fetch(28083)
        self.assertEqual(digest, fetch(28084))
        docker('restart', 'novara-ms-test-product-1', 'novara-ms-test-product-2')
        for port in [28083, 28084]:
            eventually(lambda: http('/actuator/health', base=f'http://127.0.0.1:{port}')[0] == 200, 150)
            self.assertEqual(digest, fetch(port))
        eventually(lambda: http('/api/products/1')[0] == 200, 60)
        self.evidence.append({'check': 'Shared upload before and after both provider restarts',
                              'path': path, 'sha256': digest, 'ports': [8083, 8084]})

    def test_03_mysql_restart_preserves_owned_records(self):
        counts = {schema: sql('SELECT COUNT(*) FROM ' + table, schema)
                  for schema, table in [('novara_user', 'users'), ('novara_product', 'products'), ('novara_order', 'orders')]}
        docker('restart', 'novara-ms-test-mysql')
        eventually(lambda: sql('SELECT 1') == '1', 90)
        for schema, table in [('novara_user', 'users'), ('novara_product', 'products'), ('novara_order', 'orders')]:
            self.assertEqual(counts[schema], sql('SELECT COUNT(*) FROM ' + table, schema))
        eventually(lambda: http('/api/products/1')[0] == 200, 60)
        eventually(lambda: http('/api/me', token=self.tokens['customer'])[0] == 200, 60)
        eventually(lambda: http('/api/orders/my-orders', token=self.tokens['customer'])[0] == 200, 60)
        self.evidence.append({'check': 'MySQL restart preserves all owned schemas and application access', 'counts': counts})


if __name__ == '__main__':
    unittest.main(verbosity=2)
