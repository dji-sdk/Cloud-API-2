# ── Stage 1: Vite 构建 ──────────────────────────────────
# 注意：构建上下文为 skeleton/（见 docker-compose.yml / .gitlab-ci.yml），
# 其中 docs/user-guide 为可选内容（源码包不随附 docs/），存在时由 vite copy
# 插件写入产物；不存在时自动跳过，不影响构建与运行。
FROM node:20-alpine AS builder
WORKDIR /app/web

# VITE_* 变量在构建期烘入产物（修改后需 --build 重建）
ARG VITE_FH2_ADDRESS
ARG VITE_FH2_PORT=30812
ARG VITE_FH2_PRJ_ID
ARG VITE_DEFAULT_THEME=dark
ARG VITE_PRIMARY_COLOR=#1a73e8
ARG VITE_PRIMARY_HOVER_COLOR=
ARG VITE_MOCK_ENABLED=false
ARG VITE_MAP_PROVIDER=esri
# 警告：VITE_BING_KEY / VITE_TIANDITU_KEY 不要通过 build-arg 传入真实 key，
# 否则 key 会被烙印到镜像层（docker history 可提取）。
# 请保持默认空值，改用运行时注入：deploy.env → docker-entrypoint.sh → config.js。
ARG VITE_BING_KEY=
ARG VITE_TIANDITU_KEY=

ENV VITE_FH2_ADDRESS=$VITE_FH2_ADDRESS \
    VITE_FH2_PORT=$VITE_FH2_PORT \
    VITE_FH2_PRJ_ID=$VITE_FH2_PRJ_ID \
    VITE_DEFAULT_THEME=$VITE_DEFAULT_THEME \
    VITE_PRIMARY_COLOR=$VITE_PRIMARY_COLOR \
    VITE_PRIMARY_HOVER_COLOR=$VITE_PRIMARY_HOVER_COLOR \
    VITE_MOCK_ENABLED=$VITE_MOCK_ENABLED \
    VITE_MAP_PROVIDER=$VITE_MAP_PROVIDER \
    VITE_BING_KEY=$VITE_BING_KEY \
    VITE_TIANDITU_KEY=$VITE_TIANDITU_KEY

COPY web/package*.json ./
RUN npm ci
# 拷贝前端源码并构建（构建缓存只依赖 web/，不受其他模块或 docs 变更影响）
COPY web/ .
RUN npm run build

# ── fov-demo 子应用构建（同源部署在 /fov-demo/）──────────
WORKDIR /app/fov-demo-web
COPY fov-demo-web/package*.json ./
RUN npm ci
COPY fov-demo-web/ .
RUN npm run build
RUN mkdir -p /app/web/dist/fov-demo && cp -r /app/fov-demo-web/dist/* /app/web/dist/fov-demo/

# 可选地补充使用说明文档（docs/user-guide）。源码包不含 docs/ 时跳过；
# 放在所有前端构建之后，避免 docs 等非前端变更导致 Vite / fov-demo 构建缓存失效。
COPY . /app/ctx
RUN mkdir -p /app/web/dist/docs/user-guide && \
    if [ -d /app/ctx/docs/user-guide ]; then \
      cp -R /app/ctx/docs/user-guide/. /app/web/dist/docs/user-guide/; \
      if [ -f "/app/web/dist/docs/user-guide/使用说明文档.html" ]; then \
        cp "/app/web/dist/docs/user-guide/使用说明文档.html" /app/web/dist/docs/user-guide/index.html; \
        rm -f "/app/web/dist/docs/user-guide/使用说明文档.html"; \
      fi; \
    fi && rm -rf /app/ctx

# ── Stage 2: Nginx 服务（非特权镜像，PAAS-CI-04）────────
FROM nginxinc/nginx-unprivileged:alpine
COPY --from=builder --chown=nginx:nginx /app/web/dist /usr/share/nginx/html
COPY --chown=nginx:nginx web/nginx.conf /etc/nginx/conf.d/default.conf
COPY web/docker-entrypoint.sh /docker-entrypoint.sh
USER root
# 安装 CA 证书，供 FH2_PROXY_SSL_VERIFY=on（默认）时反代校验上游证书（内部 CA 可用 FH2_PROXY_SSL_CA 覆盖）
RUN chmod +x /docker-entrypoint.sh && chown nginx:nginx /docker-entrypoint.sh \
    && apk add --no-cache ca-certificates
USER nginx
# 8080 明文；8443 是挂载证书后由 docker-entrypoint.sh 生成的原生 HTTPS 监听
# （非特权用户绑不了 443，对外映射由部署侧决定，如 hostPort 8083）
EXPOSE 8080 8443
ENTRYPOINT ["/docker-entrypoint.sh"]
