# 使用轻量 Nginx Alpine 镜像承载静态页面。
FROM nginx:1.27-alpine

# 删除默认站点配置，避免与项目配置冲突。
RUN rm -f /etc/nginx/conf.d/default.conf

# 复制容器专用 Nginx 配置。
COPY conf/nginx.docker.conf /etc/nginx/nginx.conf

# 复制全部前端静态资源。
COPY html/hmdp /usr/share/nginx/html/hmdp

# 暴露前端访问端口。
EXPOSE 8090

# 以前台模式启动 Nginx，保证容器持续运行。
CMD ["nginx", "-g", "daemon off;"]
