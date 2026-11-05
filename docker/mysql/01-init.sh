#!/bin/sh
set -eu

# A restricted password alphabet makes provisioning SQL unambiguous.
for secret in "$MYSQL_ROOT_PASSWORD" "$APP_DB_PASSWORD" "$TEST_DB_PASSWORD"; do
    case "$secret" in
        ''|*[!A-Za-z0-9_]*) echo 'Use alphanumeric/underscore local database passwords.' >&2; exit 1 ;;
    esac
    if [ "${#secret}" -lt 16 ]; then
        echo 'Local database passwords must contain at least 16 characters.' >&2
        exit 1
    fi
done

export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysql --protocol=socket -uroot <<'SQL'
CREATE DATABASE IF NOT EXISTS marketing_benefit CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS marketing_benefit_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SQL

# Both schemas use exactly the same single source of table DDL.
mysql --protocol=socket -uroot marketing_benefit < /opt/marketing-benefit/schema.sql
mysql --protocol=socket -uroot marketing_benefit_test < /opt/marketing-benefit/schema.sql

mysql --protocol=socket -uroot <<SQL
CREATE USER IF NOT EXISTS 'marketing_benefit_app'@'%' IDENTIFIED BY '$APP_DB_PASSWORD';
CREATE USER IF NOT EXISTS 'marketing_benefit_test'@'%' IDENTIFIED BY '$TEST_DB_PASSWORD';
GRANT SELECT, INSERT ON marketing_benefit.coupon_template TO 'marketing_benefit_app'@'%';
GRANT SELECT, INSERT, DELETE ON marketing_benefit_test.coupon_template TO 'marketing_benefit_test'@'%';
SQL
echo 'Initialized project schemas and least-privilege users; existing rows and passwords were preserved.'
