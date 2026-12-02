#!/bin/sh
# db-init 컨테이너가 실행한다. 데이터를 지우지 않고 테이블·샘플·계정을 최신으로 맞춘다.
set -e
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
run() { mysql -hmysql -uroot --default-character-set=utf8mb4 "$@"; }

run < /database/01-schema.sql
run < /database/02-seed.sql

# 서비스별 DB 계정: 자기 스키마에만 접근 (비밀번호에는 작은따옴표를 쓰지 않는다)
account() {
  run <<SQL
CREATE USER IF NOT EXISTS '$1'@'%' IDENTIFIED BY '$3';
ALTER USER '$1'@'%' IDENTIFIED BY '$3';
GRANT SELECT, INSERT, UPDATE, DELETE ON $2.* TO '$1'@'%';
SQL
}
account charger_user charger_db "$CHARGER_DB_PASSWORD"
account reservation_user reservation_db "$RESERVATION_DB_PASSWORD"
account notification_user notification_db "$NOTIFICATION_DB_PASSWORD"
echo "DB 준비 완료"
