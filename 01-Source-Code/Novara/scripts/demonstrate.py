"""Repeatable live demonstration. Only manages this project's selected Compose stack."""
import argparse
import json
import subprocess
import time
import uuid
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--test', action='store_true', help='Use only novara-ms-test')
parser.add_argument('--outage', action='store_true', help='Temporarily pause both selected Product containers to demonstrate Sentinel')
args = parser.parse_args()
env = dict(line.split('=', 1) for line in (ROOT / ('.env.test' if args.test else '.env')).read_text().splitlines()
           if line and not line.startswith('#'))
prefix = 'novara-ms-test' if args.test else 'novara-ms'
base = 'http://127.0.0.1:' + env['GATEWAY_PORT']
nacos = 'http://127.0.0.1:' + env['NACOS_PORT']
evidence = []


def api(path, method='GET', data=None, token=None, headers=None, origin=base):
    request_headers = dict(headers or {})
    if token:
        request_headers['Authorization'] = 'Bearer ' + token
    if data is not None:
        request_headers['Content-Type'] = 'application/json'
    request = Request(origin + path, data=json.dumps(data).encode() if data is not None else None,
                      headers=request_headers, method=method)
    try:
        response = urlopen(request, timeout=25)
    except HTTPError as error:
        response = error
    with response:
        raw = response.read()
        return response.code, json.loads(raw) if raw else None, dict(response.headers)


def require(status, expected, body=None):
    if status != expected:
        raise RuntimeError(f'Expected HTTP {expected}; received {status}: {body}')


def record(check, **result):
    item = {'check': check, **result}
    evidence.append(item)
    print(json.dumps(item, indent=2), flush=True)


def docker(*command):
    return subprocess.run(['docker', *command], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()


def eventually(check, seconds=70):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            result = check()
            if result:
                return result
        except (OSError, ValueError):
            pass
        time.sleep(1)
    raise RuntimeError('Live demonstration did not reach the expected state before timeout')


def login(role):
    status, result, _ = api('/api/auth/login', 'POST', {
        'email': role + '@novara.demo', 'password': env['DEMO_PASSWORD']})
    require(status, 200, result)
    return result['accessToken']


admin, customer = login('admin'), login('customer')
status, services, _ = api('/nacos/v1/ns/service/list?pageNo=1&pageSize=100&namespaceId=novara-ms', origin=nacos)
require(status, 200, services)
assert {'novara-user', 'novara-product', 'novara-order', 'novara-analytics', 'novara-assistant', 'novara-gateway'}.issubset(set(services['doms']))
record('Nacos registration', services=services['doms'])

instances = []
for _ in range(8):
    status, product, headers = api('/api/products/10')
    require(status, 200, product)
    instance = next(value for name, value in headers.items() if name.lower() == 'x-service-instance')
    instances.append(instance)
assert len(set(instances)) == 2
record('Actual Gateway load balancing', productInstances=instances)

codes = {'anonymousAdmin': api('/api/admin/orders')[0],
         'customerAdmin': api('/api/admin/orders', token=customer)[0],
         'internalViaGateway': api('/internal/products/low-stock')[0]}
assert codes == {'anonymousAdmin': 401, 'customerAdmin': 403, 'internalViaGateway': 404}
record('JWT and routing protection', **codes)

correlation = 'novara-demo-' + uuid.uuid4().hex
request = {'items': [{'productId': 10, 'quantity': 1}],
           'address': {'recipient': 'Demo Customer', 'phone': '4155550100', 'line1': '120 Market Street',
                       'line2': '', 'city': 'San Francisco', 'region': 'California',
                       'postalCode': '94103', 'country': 'United States'},
           'paymentMethod': 'CARD', 'simulation': 'SUCCESS', 'idempotencyKey': str(uuid.uuid4())}
status, order, _ = api('/api/orders', 'POST', request, customer, {'X-Correlation-ID': correlation})
require(status, 201, order)
assert order['payment']['status'] == 'PAID'
again, duplicate, _ = api('/api/orders', 'POST', request, customer)
require(again, 201, duplicate)
assert duplicate['id'] == order['id']
record('Distributed checkout and idempotent retry', orderId=order['id'], number=order['number'],
       customer=order['customer']['name'], items=order['items'], total=order['total'],
       payment=order['payment']['status'], correlation=correlation)
logs = docker('logs', '--since', '2m', prefix + '-order')
remote_calls = [line for line in logs.splitlines() if correlation in line and 'FEIGN ' in line]
assert any('/internal/users/' in line for line in remote_calls)
assert any('/internal/products/reservations/' in line for line in remote_calls)
record('Correlated real OpenFeign calls', lines=remote_calls)

cache_key = 'categories::SimpleKey []'
docker('exec', prefix + '-redis', 'redis-cli', 'DEL', cache_key)


def stats():
    raw = docker('exec', prefix + '-redis', 'redis-cli', 'INFO', 'stats')
    return {key: int(value) for key, value in (line.split(':', 1) for line in raw.splitlines() if ':' in line)
            if key in ['keyspace_hits', 'keyspace_misses']}


before = stats()
for _ in range(2):
    status, body, _ = api('/api/categories')
    require(status, 200, body)
after = stats()
assert after['keyspace_hits'] > before['keyspace_hits']
assert after['keyspace_misses'] > before['keyspace_misses']
ttl = int(docker('exec', prefix + '-redis', 'redis-cli', 'TTL', cache_key))
assert 0 < ttl <= 300
slug = 'demo-' + uuid.uuid4().hex[:10]
status, category, _ = api('/api/admin/categories', 'POST', {'name': 'Live cache demonstration', 'slug': slug}, admin)
require(status, 201, category)
try:
    assert docker('exec', prefix + '-redis', 'redis-cli', 'EXISTS', cache_key) == '0'
    assert any(c['id'] == category['id'] for c in api('/api/categories')[1])
    status, body, _ = api('/api/admin/categories/' + str(category['id']), 'PUT', {'name': 'Refreshed category', 'slug': slug}, admin)
    require(status, 200, body)
    assert docker('exec', prefix + '-redis', 'redis-cli', 'EXISTS', cache_key) == '0'
    assert any(c['id'] == category['id'] and c['name'] == 'Refreshed category' for c in api('/api/categories')[1])
finally:
    status, body, _ = api('/api/admin/categories/' + str(category['id']), 'DELETE', token=admin)
    require(status, 204, body)
assert docker('exec', prefix + '-redis', 'redis-cli', 'EXISTS', cache_key) == '0'
record('Redis miss, hit, TTL and create/update/delete invalidation', before=before, after=after, ttlSeconds=ttl)

message = 'NOVARA live configuration ' + uuid.uuid4().hex[:8]
form = urlencode({'dataId': 'novara-product.yml', 'group': 'DEFAULT_GROUP', 'tenant': 'novara-ms',
                  'type': 'yaml', 'content': 'demo:\n  message: ' + message + '\n'}).encode()
with urlopen(Request(nacos + '/nacos/v1/cs/configs', data=form, method='POST'), timeout=10) as response:
    assert response.read() == b'true'


def refreshed():
    results = [api('/api/demo/config', token=admin)[1] for _ in range(4)]
    return results if all(r.get('message') == message for r in results) and len({r['instance'] for r in results}) == 2 else None


record('Dynamic configuration without restart', responses=eventually(refreshed))
if args.outage:
    containers = [prefix + '-product-1', prefix + '-product-2']
    docker('pause', *containers)
    try:
        degraded = []
        for _ in range(8):
            degraded.append(api('/api/demo/catalog', token=admin)[1])
            if degraded[-1].get('protection') == 'CIRCUIT_OPEN':
                break
        assert all(item['degraded'] for item in degraded)
        assert any(item.get('protection') == 'CIRCUIT_OPEN' for item in degraded)
        record('Provider outage and Sentinel open circuit', responses=degraded)
    finally:
        docker('unpause', *containers)

    def recovered():
        status, result, _ = api('/api/demo/catalog', token=admin)
        return result if status == 200 and result.get('degraded') is False else None

    result = eventually(recovered)
    record('Sentinel recovered', reason=result['reason'])

output = ROOT / '.runtime' / ('demo-test-evidence.json' if args.test else 'demo-evidence.json')
output.parent.mkdir(exist_ok=True)
output.write_text(json.dumps(evidence, indent=2))
print('Demonstration verified. Evidence: ' + str(output))
