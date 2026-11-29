# syntax=docker/dockerfile:1.7
# Build from this directory:  docker build -t workflow-ui frontend
FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# Runs as an unprivileged user on port 8080.
FROM nginxinc/nginx-unprivileged:1.29-alpine
LABEL org.opencontainers.image.title="workflow-ui" \
      org.opencontainers.image.licenses="MIT"

COPY docker/nginx.conf.template /etc/nginx/templates/default.conf.template
COPY docker/proxy-common.inc /etc/nginx/conf.d/proxy-common.inc
COPY docker/40-write-config.sh /docker-entrypoint.d/40-write-config.sh
COPY --from=build /app/dist /usr/share/nginx/html

USER root
RUN chmod +x /docker-entrypoint.d/40-write-config.sh \
 && chown nginx /usr/share/nginx/html /usr/share/nginx/html/config.js
USER nginx

# Where nginx forwards API calls (service names inside docker compose by default).
ENV WORKFLOW_SERVICE_URL=http://workflow-service:8081 \
    EXECUTION_SERVICE_URL=http://execution-service:8082 \
    AUTH_ENABLED=false \
    OIDC_AUTHORITY="" \
    OIDC_CLIENT_ID="" \
    OIDC_SCOPE="openid profile"

EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
