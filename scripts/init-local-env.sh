#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
python3 - <<'PY'
import os
import secrets

# Exclusive creation: never overwrite an existing local configuration.
try:
    fd = os.open('.env', os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
except FileExistsError:
    raise SystemExit('.env already exists; left unchanged.')
with os.fdopen(fd, 'w') as output:
    output.write('MYSQL_HOST=127.0.0.1\nMYSQL_PORT=13306\n')
    for key in ('MYSQL_ROOT_PASSWORD', 'APP_DB_PASSWORD', 'TEST_DB_PASSWORD',
                'APP_MIGRATION_PASSWORD', 'TEST_MIGRATION_PASSWORD'):
        output.write(f'{key}={secrets.token_hex(24)}\n')
print('Created .env with local random credentials (mode 0600); values were not printed.')
PY
