FROM nginx:1.27-alpine AS base
RUN rm -f /usr/share/nginx/html/*
COPY assets /usr/share/nginx/html/assets

# 손님용 이미지 (관리자 파일 없음)
FROM base AS user
COPY nginx.user.conf /etc/nginx/conf.d/default.conf
COPY user /usr/share/nginx/html/user
EXPOSE 80

# 관리자용 이미지
FROM base AS admin
COPY nginx.admin.conf /etc/nginx/conf.d/default.conf
COPY admin /usr/share/nginx/html/admin
EXPOSE 80
