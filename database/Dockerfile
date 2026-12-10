# Kubernetes용 DB 준비 이미지 (docker compose는 이 파일을 쓰지 않고 database/ 폴더를 그대로 연결한다)
FROM mysql:8.0
COPY 01-schema.sql 02-seed.sql apply.sh /database/
