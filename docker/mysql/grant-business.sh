#!/bin/sh
set -eu
# Run only on a confirmed, authorized target, after guarded migration to V2.
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysql --protocol=socket -hlocalhost -uroot <<'SQL'
GRANT SELECT, INSERT ON marketing_benefit.coupon_template TO 'marketing_benefit_app'@'%';
GRANT SELECT, INSERT, DELETE ON marketing_benefit_test.coupon_template TO 'marketing_benefit_test'@'%';
SQL
echo 'Granted J-M01 business table permissions; no history-table or DDL privileges.'
