# 서비스별 DB 계정 생성: 각 서비스는 자기 스키마에만 접근한다.
# (비밀번호에는 작은따옴표를 쓰지 않는다)
mysql -uroot -p"$MYSQL_ROOT_PASSWORD" <<SQL
CREATE USER 'charger_user'@'%' IDENTIFIED BY '$CHARGER_DB_PASSWORD';
GRANT SELECT, INSERT, UPDATE, DELETE ON charger_db.* TO 'charger_user'@'%';
SQL
