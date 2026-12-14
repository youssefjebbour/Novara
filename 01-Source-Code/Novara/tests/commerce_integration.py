import concurrent.futures
import unittest
import uuid
from urllib.request import Request, urlopen
from api_integration import http, sql, eventually, ENV, BASE, checkout


class ReturnsAndReceiptsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tokens = {}
        for role in ['admin', 'staff', 'customer']:
            status, data, _ = http('/api/auth/login', 'POST', {'email': role+'@novara.demo', 'password': ENV['DEMO_PASSWORD']})
            assert status == 200, data
            cls.tokens[role] = data['accessToken']
        status, data, _ = http('/api/auth/register', 'POST', {'name': 'Other buyer', 'email': uuid.uuid4().hex+'@test.invalid', 'password': 'TestPassword!2026'})
        assert status == 201, data
        cls.other = data['accessToken']

    def product_order(self, quantity=2):
        data = {'sku': 'RETURN-'+uuid.uuid4().hex[:12], 'name': 'Return test product', 'description': 'Isolated test', 'price': '29.00', 'compareAtPrice': None, 'categoryId': 1, 'active': True, 'featured': False, 'specifications': 'Test: isolated', 'images': ['/media/catalog/nv-mon-27-0.jpg']}
        status, product, _ = http('/api/admin/products', 'POST', data, self.tokens['admin'])
        self.assertEqual(201, status, product)
        http('/api/admin/inventory/adjustments', 'POST', {'productId': product['id'], 'delta': 10, 'reason': 'Return test opening stock'}, self.tokens['admin'])
        status, order, _ = http('/api/orders', 'POST', checkout(product['id'], quantity=quantity), self.tokens['customer'])
        self.assertEqual(201, status, order)
        for state in ['CONFIRMED', 'PROCESSING']:
            status, _, _ = http(f"/api/admin/orders/{order['id']}/status", 'PATCH', {'status': state, 'note': 'Return test'}, self.tokens['admin'])
            self.assertEqual(200, status)
        return product, order

    def apply(self, order, quantity=1, token=None):
        return http(f"/api/orders/{order['id']}/returns", 'POST', {'reason': 'DAMAGED', 'explanation': 'Damage on arrival', 'items': [{'orderItemId': order['items'][0]['orderItemId'], 'quantity': quantity}]}, token or self.tokens['customer'])

    def pdf(self, path, token):
        with urlopen(Request(BASE+path, headers={'Authorization':'Bearer '+token}), timeout=30) as response:
            self.assertEqual('application/pdf', response.headers['Content-Type'])
            result = response.read()
            self.assertTrue(result.startswith(b'%PDF'))
            return result

    def test_partial_refund_retry_and_received_inventory(self):
        product, order = self.product_order()
        original = self.pdf(f"/api/orders/{order['id']}/receipt", self.tokens['customer'])
        self.assertEqual(404, self.apply(order, token=self.other)[0])
        status, application, _ = self.apply(order)
        self.assertEqual(201, status, application)
        self.assertEqual(29, application['refundAmount'])
        rid = application['id']
        self.assertEqual(403, http(f'/api/admin/returns/{rid}/decision', 'POST', {'status':'APPROVED','note':'Approve'}, self.tokens['staff'])[0])
        self.assertEqual(409, http(f'/api/admin/returns/{rid}/refund', 'POST', {'simulation':'SUCCESS'}, self.tokens['admin'])[0])
        self.assertEqual(200, http(f'/api/admin/returns/{rid}/decision', 'POST', {'status':'APPROVED','note':'Approved after inspection'}, self.tokens['admin'])[0])
        status, failed, _ = http(f'/api/admin/returns/{rid}/refund', 'POST', {'simulation':'DECLINE'}, self.tokens['admin'])
        self.assertEqual(200, status, failed)
        self.assertEqual('REFUND_FAILED', failed['status'])
        with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
            results = list(pool.map(lambda _: http(f'/api/admin/returns/{rid}/refund', 'POST', {'simulation':'SUCCESS'}, self.tokens['admin']), range(3)))
        self.assertTrue(all(r[0] == 200 for r in results), results)
        self.assertEqual('1', sql(f'SELECT COUNT(*) FROM refunds WHERE application_id={rid}'))
        self.assertEqual('29.00', sql(f"SELECT amount FROM refunds WHERE application_id={rid} AND status='COMPLETED'"))
        self.assertEqual(8, http('/api/products/'+str(product['id']))[1]['stock'])
        self.assertEqual(original, self.pdf(f"/api/orders/{order['id']}/receipt", self.tokens['customer']))
        self.pdf(f'/api/returns/{rid}/receipt', self.tokens['customer'])
        self.assertEqual(404, http(f'/api/returns/{rid}/receipt', token=self.other)[0])
        for _ in range(2):
            self.assertEqual(200, http(f'/api/admin/returns/{rid}/receive','POST',{'note':'Received and accepted one returned unit'},self.tokens['admin'])[0])
        eventually(lambda: http('/api/products/'+str(product['id']))[1]['stock']==9, 60)
        self.assertEqual('1', sql(f"SELECT COUNT(*) FROM stock_receipts WHERE id='return-{rid}'", 'novara_product'))
        self.assertEqual(409, self.apply(order, quantity=2)[0])
        status, second, _ = self.apply(order)
        self.assertEqual(201,status,second)
        self.assertEqual(409,self.apply(order)[0])
        self.assertEqual('1', sql(f"SELECT COUNT(*) FROM notifications WHERE event_key IN (SELECT CONCAT('return-history:',id) FROM return_history WHERE application_id={rid} AND status='REFUNDED')"))

    def test_rejection_releases_quantity_and_requires_note(self):
        _, order = self.product_order(quantity=1)
        _, application, _ = self.apply(order)
        rid=application['id']
        self.assertEqual(400,http(f'/api/admin/returns/{rid}/decision','POST',{'status':'REJECTED','note':''},self.tokens['admin'])[0])
        self.assertEqual(200,http(f'/api/admin/returns/{rid}/decision','POST',{'status':'REJECTED','note':'Evidence does not support the claim'},self.tokens['admin'])[0])
        self.assertEqual(201,self.apply(order)[0])

    def test_notification_preferences_and_access(self):
        self.assertEqual(403,http('/api/admin/notifications',token=self.tokens['customer'])[0])
        self.assertEqual(200,http('/api/notification-preferences','PUT',{'emailEnabled':False},self.tokens['customer'])[0])
        self.assertFalse(http('/api/notification-preferences',token=self.tokens['customer'])[1]['emailEnabled'])
        self.assertEqual(200,http('/api/notification-preferences','PUT',{'emailEnabled':True},self.tokens['customer'])[0])
        self.assertFalse(http('/api/admin/notifications',token=self.tokens['admin'])[1]['configuration']['enabled'])

if __name__ == '__main__':
    unittest.main(verbosity=2)
