FROM node:22-alpine AS build

# Keep the repository's relative layout. Frontend regression tests inspect
# backend Java security code via ../../Bluethink-Portal-Backend/src/main/java/...
WORKDIR /workspace/Bluethink-Portal_Frontend
COPY Bluethink-Portal_Frontend/package*.json ./
RUN npm ci
COPY Bluethink-Portal_Frontend/ ./
COPY Bluethink-Portal-Backend/src/main/java/ /workspace/Bluethink-Portal-Backend/src/main/java/
ENV VITE_API_BASE_URL=/api
RUN npm test && npm run build

FROM nginx/nginx-unprivileged:1.30.9-alpine3.24@sha256:46616058d7d2fc49ef4c690a474cff668ad5a97e161e1e76b71d66a764c24330
USER root
RUN apk add --no-cache --upgrade "busybox>=1.37.0-r34" "busybox-binsh>=1.37.0-r34" "ssl_client>=1.37.0-r34"
RUN apk upgrade --no-cache
# curl is not used here (the health check uses busybox wget); removing it removes its security advisories.
RUN if apk info -e curl >/dev/null 2>&1; then apk del --no-cache curl; fi
USER 101
ARG BLUETHINK_RELEASE_ID=unknown
LABEL org.opencontainers.image.revision="${BLUETHINK_RELEASE_ID}"
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/Bluethink-Portal_Frontend/dist /usr/share/nginx/html
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
EXPOSE 8080
