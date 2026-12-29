FROM node:22.19.0-alpine AS build
WORKDIR /web
COPY frontend/package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-fund --no-audit
COPY frontend/ ./
COPY tests/fixtures/m0/scenario.json /tests/fixtures/m0/scenario.json
ARG VITE_M0_DEMO=on
RUN VITE_M0_DEMO="$VITE_M0_DEMO" npm run build

FROM nginx:1.28.0-alpine
COPY infra/nginx/nginx.conf /etc/nginx/nginx.conf
COPY infra/nginx/conf.d/default.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web/dist/ /usr/share/nginx/html/
EXPOSE 80
