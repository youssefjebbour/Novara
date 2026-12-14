"""Provision Assistant's own schema and transfer legacy chat history once.

Used by start.ps1/test.ps1 before the final Compose startup. Stops Gateway, Order
and Assistant during cutover. Leaves commerce tables and old chat rows intact.
Only this project's explicitly selected development or test stack is managed.
"""
import argparse
import hashlib
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TABLES = ('assistant_conversations', 'assistant_messages', 'assistant_limits')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--test', action='store_true')
    parser.add_argument('--docker-build', action='store_true', help='Use images built by the multistage Dockerfiles without the local-JAR override')
    args = parser.parse_args()
    env_file = '.env.test' if args.test else '.env'
    env = dict(line.split('=', 1) for line in (ROOT / env_file).read_text().splitlines()
               if line and not line.startswith('#'))
    password = env.get('ASSISTANT_DB_PASSWORD', '')
    if not password:
        raise RuntimeError('Run init-env.ps1 or prepare-test-env.py first')
    project = 'novara-ms-test' if args.test else 'novara-ms'
    compose = ['docker', 'compose', '--env-file', env_file, '-p', project, '-f',
               'compose.test.yml' if args.test else 'compose.yml']
    if not args.test and not args.docker_build:
        compose += ['-f', 'compose.local-build.yml']

    def run(command, input=None):
        result = subprocess.run(command, input=input, cwd=ROOT, capture_output=True, text=True, encoding='utf-8')
        if result.returncode:
            # SQL may contain a credential; never echo command input or provider environment.
            raise RuntimeError('Database upgrade command failed; inspect selected stack health and migration logs. No source data was deleted.')
        return result.stdout.strip()

    def sql(query):
        return run(['docker', 'exec', '-i', project + '-mysql', 'sh', '-c',
                    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --default-character-set=utf8mb4 -uroot -N -B --raw'], query)

    # Prevent old Order or a concurrently running Assistant from accepting chat writes.
    run(compose + ['stop', 'gateway', 'order', 'assistant'])
    run(compose + ['up', '-d', '--no-deps', '--wait', '--wait-timeout', '180', 'mysql'])
    escaped = password.replace('\\', '\\\\').replace("'", "''")
    sql("CREATE DATABASE IF NOT EXISTS novara_assistant CHARACTER SET utf8mb4;\n"
        "CREATE USER IF NOT EXISTS 'novara_assistant'@'%' IDENTIFIED BY '" + escaped + "';\n"
        "ALTER USER 'novara_assistant'@'%' IDENTIFIED BY '" + escaped + "';\n"
        "GRANT ALL ON novara_assistant.* TO 'novara_assistant'@'%';")
    # Let the service run its own Flyway migrations; provisioning never fabricates Flyway metadata.
    run(compose + ['up', '-d', '--wait', '--wait-timeout', '300', 'assistant'])
    run(compose + ['stop', 'assistant'])
    marker = sql("SELECT COUNT(*) FROM novara_assistant.assistant_imports WHERE source='novara_order_v5';")
    if marker == '1':
        print('Assistant schema ready; previous import retained without replaying old history.')
        return
    found = int(sql("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='novara_order' AND table_name IN ('assistant_conversations','assistant_messages','assistant_limits');"))
    if found not in (0, 3):
        raise RuntimeError('Incomplete legacy chat schema; resolve the old Order migrations before cutover.')
    populated = any(sql('SELECT COUNT(*) FROM novara_assistant.' + t) != '0' for t in TABLES)
    if populated:
        # Recover a committed copy interrupted before its marker, only if every row matches.
        if found != 3 or any(sql(f'SELECT * FROM novara_order.{t} ORDER BY 1;') !=
                             sql(f'SELECT * FROM novara_assistant.{t} ORDER BY 1;') for t in TABLES):
            raise RuntimeError('Assistant has divergent data without an import marker. Refusing to merge or overwrite histories.')
    counts = [0, 0]
    if found:
        # A local recovery export contains chat data; keep it in the ignored runtime directory.
        backup = ROOT / '.runtime' / (project + '-chat-before-split.sql')
        backup.parent.mkdir(exist_ok=True)
        if not backup.exists():
            dump = run(['docker', 'exec', project + '-mysql', 'sh', '-c',
                        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump --default-character-set=utf8mb4 -uroot --single-transaction --no-tablespaces novara_order ' + ' '.join(TABLES)])
            backup.write_text(dump + '\n', encoding='utf-8')
        for i, t in enumerate(TABLES[:2]):
            counts[i] = int(sql('SELECT COUNT(*) FROM novara_order.' + t))
    commands = ['START TRANSACTION;']
    if found and not populated:
        for table in TABLES:
            commands.append(f'INSERT INTO novara_assistant.{table} SELECT * FROM novara_order.{table};')
    commands.append('COMMIT;')
    sql('\n'.join(commands))
    if found:
        for table in TABLES:
            source = sql(f'SELECT * FROM novara_order.{table} ORDER BY 1;')
            dest = sql(f'SELECT * FROM novara_assistant.{table} ORDER BY 1;')
            if hashlib.sha256(source.encode()).digest() != hashlib.sha256(dest.encode()).digest():
                raise RuntimeError('Chat copy verification failed; keep services stopped and inspect the preserved source.')
    sql("INSERT INTO novara_assistant.assistant_imports VALUES ('novara_order_v5',UTC_TIMESTAMP(6),%d,%d);" % tuple(counts))
    print(f'Assistant cutover verified: {counts[0]} conversations and {counts[1]} messages; legacy rows preserved. Final Compose startup can proceed.')


if __name__ == '__main__':
    main()
