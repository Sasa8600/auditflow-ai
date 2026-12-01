# Angular UI served by nginx, which also proxies /api to api-service (same origin: no CORS).
#   docker build -t auditflow-web web/
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.29-alpine
# API_URL is substituted into the template at container start (nginx image entrypoint).
ENV API_URL=http://api-service:8080
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /src/dist/web/browser /usr/share/nginx/html
EXPOSE 8080
