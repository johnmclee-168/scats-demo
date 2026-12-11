# Web UI image for local Docker Compose and CI (in AWS the same build is served from S3 + CloudFront).
# Stage 1 builds the Vite app; stage 2 serves it with unprivileged nginx on port 8080.
FROM node:22-alpine AS build
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.27-alpine
LABEL org.opencontainers.image.title="scats-demo-web" \
      org.opencontainers.image.description="John Lee SCATS Demo - web UI (personal learning project, synthetic data)"
COPY docker/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web/dist /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
