#!/usr/bin/env python3
"""T02-B integration evidence. Creates new resources; never operates on existing project MySQL.

Usage: python3 scripts/verify-isolated.py fresh|legacy|infrastructure|regression|seal|dual-regression
Each phase leaves its isolated resources and ignored evidence for review.
"""
import hashlib
import json
import os
import re
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'target/verification/J-M02-T02-B'
OUT.mkdir(parents=True, exist_ok=True)
os.chdir(ROOT)


def run(args, *, env=None, input=None, log=None, expected=0):
    result = subprocess.run(args, input=input, env=env, text=True, capture_output=True)
    if log:
        (OUT / log).write_text(result.stdout + result.stderr)
    if expected == 0 and result.returncode != 0:
        raise RuntimeError(f'Command failed ({result.returncode}); inspect {log or args[0]}')
    if expected != 0 and result.returncode == 0:
        raise AssertionError(f'Expected refusal; inspect {log}')
    return result


def owned(context):
    if not isinstance(context, dict) or not context.get('name', '').startswith('marketing-benefit-t02b-'):
        raise RuntimeError('Refusing a non-isolated container target')
    if not context.get('token') or not context.get('container_id'):
        raise RuntimeError('Missing isolated container identity')
    cfg = context.get('env', {})
    if cfg.get('MYSQL_HOST') != '127.0.0.1' or not cfg.get('MYSQL_PORT') or cfg.get('MYSQL_PORT') == '13306':
        raise RuntimeError('Refusing an unconfirmed or original database endpoint')
    if not cfg.get('DB_SERVER_UUID'):
        raise RuntimeError('Missing confirmed isolated server UUID')
    item = json.loads(run(['docker', 'inspect', context['name']]).stdout)[0]
    if (item.get('Config', {}).get('Labels') or {}).get('marketing-benefit.verification') != context['token']:
        raise RuntimeError('Isolated container ownership label mismatch')
    if item.get('Id') != context['container_id'] or not item.get('State', {}).get('Running'):
        raise RuntimeError('Isolated container identity/state mismatch')
    bindings = item.get('HostConfig', {}).get('PortBindings', {}).get('3306/tcp', [])
    if bindings != [{'HostIp': '127.0.0.1', 'HostPort': cfg['MYSQL_PORT']}]:
        raise RuntimeError('Isolated container endpoint mismatch')
    volumes = [m.get('Name') for m in item.get('Mounts', []) if m.get('Destination') == '/var/lib/mysql']
    if volumes != [context['name'] + '-data']:
        raise RuntimeError('Isolated data volume ownership mismatch')
    if cfg.get('DB_SERVER_UUID'):
        actual = run(['docker', 'exec', context['name'], 'sh', '-c',
                      'MYSQL_PWD="$APP_MIGRATION_PASSWORD" mysql --protocol=TCP -h127.0.0.1 '
                      '-umarketing_benefit_migrator marketing_benefit -Nse "SELECT @@server_uuid,VERSION()"']).stdout.strip()
        if actual != cfg['DB_SERVER_UUID'] + '\t8.4.11':
            raise RuntimeError('Actual isolated server UUID/version mismatch')


def sql(context, statements, database=None):
    owned(context)
    command = ['docker', 'exec', '-i', context['name'], 'sh', '-c',
               'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --protocol=socket -hlocalhost -uroot --batch --raw --skip-column-names "$@"', 'sh']
    if database:
        if database not in ('marketing_benefit', 'marketing_benefit_test'):
            raise RuntimeError('Unexpected fixture schema')
        command.append(database)
    return run(command, input=statements).stdout


def create(phase):
    token = secrets.token_hex(6)
    name = f'marketing-benefit-t02b-{phase}-{token}'
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', 0))
        port = probe.getsockname()[1]
    cfg = {'MYSQL_HOST': '127.0.0.1', 'MYSQL_PORT': str(port)}
    for key in ('MYSQL_ROOT_PASSWORD', 'APP_DB_PASSWORD', 'TEST_DB_PASSWORD',
                'APP_MIGRATION_PASSWORD', 'TEST_MIGRATION_PASSWORD'):
        cfg[key] = secrets.token_hex(24)
    envfile = OUT / f'{phase}.env'
    with envfile.open('x') as output:
        os.chmod(envfile, 0o600)
        output.write(''.join(f'{k}={v}\n' for k, v in cfg.items()))
    container_envfile = OUT / f'{phase}-container.env'
    with container_envfile.open('x') as output:
        os.chmod(container_envfile, 0o600)
        output.write(''.join(f'{k}={v}\n' for k, v in cfg.items() if k.endswith('PASSWORD')))
    # An immutable image ID may be supplied; the actual server version is checked before any fixture writes.
    image = os.environ.get('T02_MYSQL_IMAGE', 'mysql:8.4.11')
    run(['docker', 'volume', 'create', '--label', f'marketing-benefit.verification={token}', name + '-data'])
    run(['docker', 'network', 'create', '--label', f'marketing-benefit.verification={token}', name + '-network'])
    # Use the real Compose health check; do not print rendered Compose configuration (it includes credentials).
    compose_env = os.environ.copy()
    compose_env.update(cfg)
    rendered = json.loads(run(['docker', 'compose', '--env-file', str(envfile), 'config', '--format', 'json'], env=compose_env).stdout)
    health = rendered['services']['mysql']['healthcheck']['test']
    if health[0] != 'CMD-SHELL' or 'coupon_template' in health[1]:
        raise RuntimeError('Unexpected infrastructure health command')
    result = run(['docker', 'run', '-d', '--name', name, '--label', f'marketing-benefit.verification={token}',
                  '--network', name + '-network', '--env-file', str(container_envfile), '-p', f'127.0.0.1:{port}:3306',
                  '--health-cmd', health[1].replace('$$', '$'), '--health-interval', '2s', '--health-timeout', '5s',
                  '--health-retries', '20', '--health-start-period', '30s',
                  '-v', name + '-data:/var/lib/mysql',
                  '-v', f'{ROOT}/docker/mysql/01-init.sh:/docker-entrypoint-initdb.d/01-init.sh:ro',
                  '-v', f'{ROOT}/docker/mysql/grant-business.sh:/opt/marketing-benefit/grant-business.sh:ro',
                  image, '--default-time-zone=+08:00'])
    context = {'name': name, 'token': token, 'container_id': result.stdout.strip(), 'env': cfg}
    deadline = time.monotonic() + 90
    while True:
        try:
            # TCP readiness avoids the entrypoint's temporary socket-only initialization server.
            ready = run(['docker', 'exec', name, 'sh', '-c',
                         'MYSQL_PWD="$APP_MIGRATION_PASSWORD" mysql --protocol=TCP -h127.0.0.1 '
                         '-umarketing_benefit_migrator marketing_benefit -Nse "SELECT VERSION(),@@server_uuid,@@global.time_zone"'])
            version, uuid, zone = ready.stdout.strip().split('\t')
            if version != '8.4.11' or zone != '+08:00':
                raise RuntimeError('Unexpected isolated MySQL version/timezone')
            break
        except (RuntimeError, ValueError):
            if time.monotonic() >= deadline:
                raise RuntimeError('Isolated MySQL readiness timeout')
            time.sleep(1)
    cfg['DB_SERVER_UUID'] = uuid
    owned(context)
    envfile.write_text(''.join(f'{k}={v}\n' for k, v in cfg.items()))
    state = OUT / f'{phase}-context.json'
    with state.open('x') as output:
        os.chmod(state, 0o600)
        json.dump(context, output)
    print(f'{phase}: created independent MySQL 8.4.11, port {port}, server default +08:00', flush=True)
    return context


def infrastructure():
    c = create('infrastructure')
    deadline = time.monotonic() + 45
    while True:
        item = json.loads(run(['docker', 'inspect', c['name']]).stdout)[0]
        if item['State']['Health']['Status'] == 'healthy':
            break
        if time.monotonic() > deadline:
            raise RuntimeError('Real Compose health check did not become healthy on empty schemas')
        time.sleep(.5)
    assert sql(c, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA IN ('marketing_benefit','marketing_benefit_test')").strip() == '0'
    result = {'healthy': True, 'business_tables': 0, 'global_time_zone': '+08:00',
              'container': c['name'], 'port': c['env']['MYSQL_PORT'], 'actual_compose_health_command': True}
    (OUT / 'infrastructure-result.json').write_text(json.dumps(result, indent=2))
    print('infrastructure: PASS real Compose health command, empty schemas, no business grants required', flush=True)


def environment(context):
    # Refuse inherited Spring/Flyway overrides; each invocation has one explicit isolated configuration.
    result = {k: v for k, v in os.environ.items() if not k.startswith(('SPRING_', 'FLYWAY_', 'MYSQL_', 'APP_', 'TEST_', 'DB_'))}
    result.update(context['env'])
    result['ISOLATED_CONTAINER_NAME'] = context['name']
    result['ISOLATED_CONTAINER_ID'] = context['container_id']
    result['ISOLATED_CONTAINER_TOKEN'] = context['token']
    return result


def migrate(context, phase, target, operation, *, expected=0, override=None):
    owned(context)
    env = environment(context)
    env.update(override or {})
    return run(['sh', 'scripts/migrate.sh', target, operation], env=env,
               log=f'{phase}-{target}-{operation}.log', expected=expected)


def grant(context):
    owned(context)
    run(['docker', 'exec', context['name'], 'sh', '/opt/marketing-benefit/grant-business.sh'])


def fresh():
    c = create('fresh')
    assert sql(c, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA IN ('marketing_benefit','marketing_benefit_test')").strip() == '0'
    # Refusal is proved on truly empty schemas, before any history table can be created.
    migrate(c, 'fresh-wrong-uuid', 'test', 'migrate', expected=1,
            override={'DB_SERVER_UUID': '00000000-0000-0000-0000-000000000000'})
    assert sql(c, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA IN ('marketing_benefit','marketing_benefit_test')").strip() == '0'
    for target in ('dev', 'test'):
        migrate(c, 'fresh', target, 'migrate')
    for schema in ('marketing_benefit', 'marketing_benefit_test'):
        assert sql(c, 'SELECT version,type,success FROM flyway_schema_history ORDER BY installed_rank', schema).strip() == '1\tSQL\t1\n2\tSQL\t1'
    grant(c)
    before = sql(c, 'SELECT * FROM marketing_benefit.flyway_schema_history; SELECT * FROM marketing_benefit_test.flyway_schema_history;')
    for target in ('dev', 'test'):
        migrate(c, 'fresh-repeat', target, 'migrate')
    assert before == sql(c, 'SELECT * FROM marketing_benefit.flyway_schema_history; SELECT * FROM marketing_benefit_test.flyway_schema_history;')
    evidence = sql(c, 'SHOW CREATE TABLE marketing_benefit_test.coupon_template; SELECT * FROM marketing_benefit_test.flyway_schema_history; '
                   "SHOW GRANTS FOR 'marketing_benefit_app'@'%'; SHOW GRANTS FOR 'marketing_benefit_test'@'%'; "
                   "SHOW GRANTS FOR 'marketing_benefit_migrator'@'%'; SHOW GRANTS FOR 'marketing_benefit_test_migrator'@'%';")
    (OUT / 'fresh-schema-history-grants.txt').write_text(evidence)
    (OUT / 'fresh-result.json').write_text(json.dumps({'pass': True, 'empty_before': True, 'wrong_uuid_no_writes': True,
                                                    'versions': ['1', '2'], 'repeat_history_unchanged': True}, indent=2))
    print('fresh: PASS empty V1/V2, pre-write refusal, repeat migration, table grants', flush=True)


def legacy():
    c = create('legacy')
    v1 = (ROOT / 'src/main/resources/db/migration/V1__create_coupon_template.sql').read_text()
    sql(c, v1.replace('VARCHAR(100)', 'VARCHAR(99)'), 'marketing_benefit')
    migrate(c, 'legacy-mismatch', 'dev', 'baseline', expected=1)
    assert sql(c, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='marketing_benefit' AND TABLE_NAME='flyway_schema_history'").strip() == '0'
    # Only this freshly-created, ownership-checked isolated fixture is reset after the negative case.
    sql(c, 'DROP TABLE coupon_template;\n' + v1, 'marketing_benefit')
    sql(c, "INSERT INTO coupon_template(id,name) VALUES (7,'旧券 😀'),(41,'  preserved spaces  '),(108,'Unicode 券'); "
           'ALTER TABLE coupon_template AUTO_INCREMENT=500;', 'marketing_benefit')
    migrate(c, 'legacy-unbaselined', 'dev', 'migrate', expected=1)
    assert sql(c, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA='marketing_benefit' AND TABLE_NAME='flyway_schema_history'").strip() == '0'
    original = sql(c, 'SELECT id,HEX(name) FROM coupon_template ORDER BY id;', 'marketing_benefit')
    dump = run(['docker', 'exec', c['name'], 'sh', '-c',
                'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --skip-lock-tables '
                '--no-tablespaces --set-gtid-purged=OFF --default-character-set=utf8mb4 marketing_benefit']).stdout
    backup = OUT / 'legacy-backup.sql'
    with backup.open('x') as output:
        os.chmod(backup, 0o600)
        output.write(dump)
    sql(c, dump, 'marketing_benefit_test')
    assert original == sql(c, 'SELECT id,HEX(name) FROM coupon_template ORDER BY id;', 'marketing_benefit_test')
    results = {}
    for target, schema in [('dev', 'marketing_benefit'), ('test', 'marketing_benefit_test')]:
        before = sql(c, 'SELECT UTC_TIMESTAMP(6)', schema).strip()
        migrate(c, 'legacy', target, 'baseline')
        migrate(c, 'legacy', target, 'migrate')
        after = sql(c, 'SELECT UTC_TIMESTAMP(6)', schema).strip()
        assert original == sql(c, 'SELECT id,HEX(name) FROM coupon_template ORDER BY id;', schema)
        assert sql(c, "SELECT COUNT(*) FROM coupon_template WHERE status='DRAFT' AND discount_amount IS NULL "
                   'AND threshold_amount IS NULL AND valid_from IS NULL AND valid_to IS NULL AND version=0 '
                   'AND created_at=updated_at', schema).strip() == '3'
        stamp = sql(c, 'SELECT DISTINCT created_at FROM coupon_template', schema).strip()
        assert before <= stamp <= after and '\n' not in stamp
        next_id = sql(c, "SELECT AUTO_INCREMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='coupon_template'", schema).strip()
        assert next_id == '500'
        history = sql(c, 'SELECT version,type,success FROM flyway_schema_history ORDER BY installed_rank', schema)
        assert history.strip() == '1\tBASELINE\t1\n2\tSQL\t1'
        results[target] = {'rows_preserved': 3, 'ids': [7, 41, 108], 'next_auto_increment': next_id,
                           'migration_time_utc': stamp, 'time_bounds_utc': [before, after], 'history': history}
    grant(c)
    results['backup_sha256'] = hashlib.sha256(backup.read_bytes()).hexdigest()
    results['restored_independent_schema'] = True
    results['unbaselined_refused_without_history'] = True
    results['mismatch_refused_without_history'] = True
    (OUT / 'legacy-result.json').write_text(json.dumps(results, indent=2))
    print('legacy: PASS backup/restore, structural refusal, explicit Baseline 1/V2, id/name/time/sequence preservation', flush=True)


def source_fingerprint():
    tracked = run(['git', 'ls-files', '-z']).stdout.split('\0')
    new = run(['git', 'ls-files', '--others', '--exclude-standard', '-z']).stdout.split('\0')
    files = {p: hashlib.sha256((ROOT / p).read_bytes()).hexdigest() if (ROOT / p).is_file() else None
             for p in sorted(set(tracked + new)) if p}
    diff = run(['git', 'diff', '--binary', '--full-index', '--no-color', '--no-ext-diff', '--no-textconv', 'HEAD', '--']).stdout
    return {'files': files, 'source_sha256': hashlib.sha256(json.dumps(files, sort_keys=True).encode()).hexdigest(),
            'head_diff_sha256': hashlib.sha256(diff.encode()).hexdigest()}


def require_frozen(freeze):
    if freeze and source_fingerprint() != json.loads(freeze.read_text()):
        raise RuntimeError('Source or HEAD diff changed after sealing; stop and establish new evidence')


def history(context, pathway):
    expected = '1\t' + ('SQL' if pathway == 'fresh' else 'BASELINE') + '\t1\n2\tSQL\t1'
    records = {}
    for schema in ('marketing_benefit', 'marketing_benefit_test'):
        actual = sql(context, 'SELECT version,type,success FROM flyway_schema_history ORDER BY installed_rank', schema).strip()
        if actual != expected:
            raise RuntimeError('Unexpected ' + pathway + ' migration history in ' + schema)
        records[schema] = actual
    return records


def fixture_snapshot(context):
    result = {}
    for schema in ('marketing_benefit', 'marketing_benefit_test'):
        rows = sql(context, 'SELECT id,HEX(name) FROM coupon_template ORDER BY id', schema)
        ddl = sql(context, 'SHOW CREATE TABLE coupon_template', schema)
        counter = re.search(r'\bAUTO_INCREMENT=(\d+)', ddl)
        result[schema] = {'id_name_sha256': hashlib.sha256(rows.encode()).hexdigest(),
                          'row_count': len(rows.splitlines()), 'auto_increment': int(counter.group(1)) if counter else 1}
    return result


def require_preserved(before, after):
    for schema in before:
        if (before[schema]['id_name_sha256'] != after[schema]['id_name_sha256']
                or before[schema]['row_count'] != after[schema]['row_count']):
            raise RuntimeError('Original fixture id/name changed: ' + schema)
        if after[schema]['auto_increment'] < before[schema]['auto_increment']:
            raise RuntimeError('Unexpected auto-increment rollback: ' + schema)


def regression(pathway='fresh', freeze=None):
    global OUT
    context_root = ROOT / 'target/verification/J-M02-T02-B'
    c = json.loads((context_root / (pathway + '-context.json')).read_text())
    original_out = OUT
    output_root = ROOT / 'target/verification/J-M02-T02-B-FIX01' if freeze else OUT
    iteration = 1
    while (output_root / f'regression-{pathway}-{iteration}').exists():
        iteration += 1
    OUT = output_root / f'regression-{pathway}-{iteration}'
    OUT.mkdir()
    owned(c)
    require_frozen(freeze)
    env = environment(c)
    history_before = history(c, pathway)
    fixture_before = fixture_snapshot(c)
    (OUT / 'fixture-before.json').write_text(json.dumps(fixture_before, indent=2))
    (OUT / 'history-before.json').write_text(json.dumps(history_before, indent=2))
    if pathway == 'legacy':
        for schema in ('marketing_benefit', 'marketing_benefit_test'):
            if sql(c, 'SELECT id FROM coupon_template WHERE id IN (7,41,108) ORDER BY id', schema).strip() != '7\n41\n108':
                raise RuntimeError('Original legacy fixture IDs are missing before tests')
    commands = [('maven-test.log', ['./mvnw', '-B', '-ntp', 'test']),
                ('maven-package.log', ['./mvnw', '-B', '-ntp', 'package'])]
    outcomes = []
    import shutil
    for logfile, command in commands:
        owned(c)
        require_frozen(freeze)
        result = run(command, env=env, log=logfile)
        outcomes.append({'command': command, 'exit_code': result.returncode, 'log': logfile,
                         'source_fingerprint': json.loads(freeze.read_text()) if freeze else source_fingerprint()})
        print(f'{pathway} {logfile}: exit {result.returncode}', flush=True)
        shutil.copytree(ROOT / 'target/surefire-reports', OUT / ('test-surefire-reports' if logfile == 'maven-test.log' else 'package-surefire-reports'))
        require_preserved(fixture_before, fixture_snapshot(c))
        history(c, pathway)
        require_frozen(freeze)
    (OUT / 'maven-results.json').write_text(json.dumps(outcomes, indent=2))
    artifact = OUT / 'verified-app.jar'
    shutil.copy2(ROOT / 'target/marketing-benefit-service-0.0.1-SNAPSHOT.jar', artifact)
    jar_sha = hashlib.sha256(artifact.read_bytes()).hexdigest()
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', 0))
        port = probe.getsockname()[1]
    base = f'http://127.0.0.1:{port}/api/v1/coupon-templates'
    full_history_before = sql(c, 'SELECT * FROM marketing_benefit_test.flyway_schema_history')
    created = None
    runtime = []
    for attempt in (1, 2):
        owned(c)
        require_frozen(freeze)
        with (OUT / f'jar-start-{attempt}.log').open('w') as log:
            command = ['./scripts/with-env.sh', '--env-file', str(context_root / (pathway + '.env')),
                       'java', '-jar', str(artifact), '--spring.profiles.active=test', f'--server.port={port}']
            proc = subprocess.Popen(command, env=env, stdout=log, stderr=subprocess.STDOUT)
            entry = {'attempt': attempt, 'command': command, 'jar_sha256': jar_sha}
            try:
                deadline = time.monotonic() + 45
                while True:
                    try:
                        urllib.request.urlopen(base + '/9223372036854775807', timeout=1)
                    except urllib.error.HTTPError as e:
                        if e.code == 404:
                            break
                    except OSError:
                        pass
                    if proc.poll() is not None or time.monotonic() > deadline:
                        raise RuntimeError('Isolated JAR did not become ready')
                    time.sleep(.2)
                if attempt == 1:
                    req = urllib.request.Request(base, data=json.dumps({'name': '  FIX01 HTTP 😀  '}).encode(),
                                                 headers={'Content-Type': 'application/json'}, method='POST')
                    with urllib.request.urlopen(req) as response:
                        assert response.status == 201
                        created = json.load(response)
                        assert set(created) == {'id', 'name'} and created['name'] == 'FIX01 HTTP 😀'
                        assert response.headers['Location'] == '/api/v1/coupon-templates/' + str(created['id'])
                        entry['post_status'] = response.status
                        entry['location'] = response.headers['Location']
                    try:
                        urllib.request.urlopen(urllib.request.Request(base, data=b'{"name":"   "}',
                                                headers={'Content-Type': 'application/json'}, method='POST'))
                    except urllib.error.HTTPError as e:
                        assert e.code == 400
                        entry['blank_name_status'] = e.code
                    else:
                        raise AssertionError('Blank name unexpectedly accepted')
                with urllib.request.urlopen(base + '/' + str(created['id'])) as response:
                    assert response.status == 200 and json.load(response) == created
                    entry.update({'get_status': response.status, 'id': created['id']})
            finally:
                proc.terminate()
                entry['shutdown_exit'] = proc.wait(timeout=15)
                runtime.append(entry)
    assert full_history_before == sql(c, 'SELECT * FROM marketing_benefit_test.flyway_schema_history')
    sql(c, f'DELETE FROM coupon_template WHERE id={int(created["id"])}', 'marketing_benefit_test')
    after = fixture_snapshot(c)
    require_preserved(fixture_before, after)
    history_after = history(c, pathway)
    (OUT / 'fixture-after.json').write_text(json.dumps(after, indent=2))
    (OUT / 'history-after.json').write_text(json.dumps(history_after, indent=2))
    require_frozen(freeze)
    (OUT / 'runtime-results.json').write_text(json.dumps({'runs': runtime, 'history_unchanged': True,
        'fixture_id_name_unchanged': True, 'jar_sha256': jar_sha,
        'source_fingerprint': json.loads(freeze.read_text()) if freeze else source_fingerprint()}, indent=2))
    print(pathway + ': PASS full test/package, POST/GET/restart, exact history, original fixture preservation', flush=True)
    OUT = original_out


if __name__ == '__main__':
    if len(sys.argv) == 2 and sys.argv[1] == 'seal':
        directory = ROOT / 'target/verification/J-M02-T02-B-FIX01'
        directory.mkdir(exist_ok=True)
        freeze = directory / 'source-freeze.json'
        with freeze.open('x') as output:
            fingerprint = source_fingerprint()
            json.dump(fingerprint, output, indent=2)
        print(json.dumps({k: v for k, v in fingerprint.items() if k != 'files'}, indent=2))
    elif len(sys.argv) == 2 and sys.argv[1] == 'dual-regression':
        freeze = ROOT / 'target/verification/J-M02-T02-B-FIX01/source-freeze.json'
        if not freeze.is_file():
            raise SystemExit('Seal final source to source-freeze.json before dual regression')
        regression('fresh', freeze)
        regression('legacy', freeze)
    elif len(sys.argv) == 2 and sys.argv[1] in ('fresh', 'legacy', 'infrastructure', 'regression'):
        globals()[sys.argv[1]]()
    else:
        raise SystemExit(__doc__)
