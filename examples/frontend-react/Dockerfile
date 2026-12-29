# Frontend image: build the SPA with Node, serve it with nginx. nginx forwards /api to BACKEND_URL
# (set it when running the container), so the browser sees one origin and no CORS is involved.
# VITE_ENGINE_LINKS is read at build time: pass it with --build-arg.

FROM node:26.15.1-alpine AS build
WORKDIR /app

COPY package.json package-lock.json .npmrc ./
RUN npm ci

ARG VITE_ENGINE_LINKS=""
COPY . .
RUN npm run build

FROM nginx:1.31-alpine AS serve
ENV BACKEND_URL=http://localhost:8101
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
