from pathlib import Path
import secrets,re
root=Path(__file__).resolve().parents[1]
env=root/'.env.test'
if not env.exists():
 values={k:secrets.token_hex(32) for k in ['MYSQL_ROOT_PASSWORD','USER_DB_PASSWORD','PRODUCT_DB_PASSWORD','ORDER_DB_PASSWORD','ASSISTANT_DB_PASSWORD','JWT_SECRET','INTERNAL_TOKEN']}
 values.update(DEMO_PASSWORD='Test-'+secrets.token_urlsafe(16),DEMO_SEED='true',GATEWAY_PORT='28080',STOREFRONT_PORT='25174',ADMIN_PORT='25175',NACOS_PORT='28848')
 env.write_text('\n'.join(k+'='+v for k,v in values.items())+'\n')
if 'ASSISTANT_DB_PASSWORD=' not in env.read_text():
 with env.open('a') as f:f.write('\nASSISTANT_DB_PASSWORD='+secrets.token_hex(32)+'\n')
text=(root/'compose.yml').read_text().replace('name: novara-ms\n','name: novara-ms-test\n').replace('container_name: novara-ms-','container_name: novara-ms-test-').replace('name: novara-ms-network','name: novara-ms-test-network')
# Reuse the tested images, not production data or networks.
for svc in ['user','product-1','product-2','order','analytics','assistant','gateway','storefront','admin']:
 pattern=r'(  '+re.escape(svc)+r':\n    container_name: [^\n]+\n)    build:.*?(?=    (?:environment:|ports:|depends_on:))'
 text=re.sub(pattern,lambda m:m.group(1)+'    image: novara-ms-'+svc+'\n',text,flags=re.S)
for svc,port in [('user',8082),('product-1',8083),('product-2',8084),('order',8085),('analytics',8086),('assistant',8087)]:
 text=text.replace('    container_name: novara-ms-test-'+svc+'\n','    container_name: novara-ms-test-'+svc+f'\n    ports: ["127.0.0.1:{20000+port}:{port}"]\n')
(root/'compose.test.yml').write_text(text)
print('Prepared independent novara-ms-test stack with fresh secrets and isolated volumes.')
