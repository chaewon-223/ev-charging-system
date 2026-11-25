FROM nginx:1.27-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY index.html /usr/share/nginx/html/index.html
COPY admin /usr/share/nginx/html/admin
COPY user /usr/share/nginx/html/user
COPY assets /usr/share/nginx/html/assets

EXPOSE 80
