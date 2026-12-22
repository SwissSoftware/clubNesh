# Production image of the web app behind Caddy (task 10.1). Build context: app-expo/
# Caddy serves the static Expo web build and forwards /api to the backend (see deploy/Caddyfile).
FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# Address of the backend, inlined into the bundle at build time (src/config.ts): the app's own origin.
ARG EXPO_PUBLIC_API_BASE_URL
RUN test -n "$EXPO_PUBLIC_API_BASE_URL" && npm run build:web

FROM caddy:2-alpine
COPY --from=build /src/dist /srv
