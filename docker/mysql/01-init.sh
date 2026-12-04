#!/bin/sh
set -eu

# A restricted password alphabet makes provisioning SQL unambiguous.
for secret in "$MYSQL_ROOT_PASSWORD" "$APP_DB_PASSWORD" "$TEST_DB_PASSWORD" "$APP_MIGRATION_PASSWORD" "$TEST_MIGRATION_PASSWORD"; do
    case "$secret" in
        ''|*[!A-Za-z0-9_]*) echo 'Use alphanumeric/underscore local database passwords.' >&2; exit 1 ;;
    esac
    if [ "${#secret}" -lt 16 ]; then
        echo 'Local database passwords must contain at least 16 characters.' >&2
        exit 1
    fi
done

export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysql --protocol=socket -hlocalhost -uroot <<'SQL'
CREATE DATABASE IF NOT EXISTS marketing_benefit CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS marketing_benefit_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SQL

mysql --protocol=socket -hlocalhost -uroot <<SQL
CREATE USER IF NOT EXISTS 'marketing_benefit_app'@'%' IDENTIFIED BY '$APP_DB_PASSWORD';
CREATE USER IF NOT EXISTS 'marketing_benefit_test'@'%' IDENTIFIED BY '$TEST_DB_PASSWORD';
CREATE USER IF NOT EXISTS 'marketing_benefit_migrator'@'%' IDENTIFIED BY '$APP_MIGRATION_PASSWORD';
CREATE USER IF NOT EXISTS 'marketing_benefit_test_migrator'@'%' IDENTIFIED BY '$TEST_MIGRATION_PASSWORD';
GRANT SELECT, INSERT, UPDATE, CREATE, ALTER, INDEX ON marketing_benefit.* TO 'marketing_benefit_migrator'@'%';
GRANT SELECT, INSERT, UPDATE, CREATE, ALTER, INDEX ON marketing_benefit_test.* TO 'marketing_benefit_test_migrator'@'%';
SQL
echo 'Initialized infrastructure only; run guarded migrations, then grant business table access.'
