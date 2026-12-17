# syntax=docker/dockerfile:1.7

# ---------- Étape 1 : compilation React avec Node ----------
FROM node:22-bookworm-slim AS build
WORKDIR /app

# Le cache npm est conservé entre deux constructions (BuildKit) : les dépendances ne sont pas retéléchargées
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --ignore-scripts

# Reconstruit le binaire natif lightningcss (nécessaire après --ignore-scripts, comme dans la CI)
RUN --mount=type=cache,target=/root/.npm npm rebuild lightningcss

COPY . .

# URL d'API optionnelle au build (Vite grave les VITE_* dans le bundle)
ARG VITE_API_URL
ENV VITE_API_URL=${VITE_API_URL}

RUN npm run build

# ---------- Étape 2 : image d'exécution (légère, sans Node ni npm) ----------
FROM nginxinc/nginx-unprivileged:1.27

# Mise à jour des paquets système pour corriger les CVE OS (image Debian, comme le backend)
USER root
RUN apt-get update \
 && apt-get upgrade -y --no-install-recommends \
 && rm -rf /var/lib/apt/lists/*

# Configuration Nginx (SPA fallback + headers + écoute sur 8080)
COPY nginx.conf /etc/nginx/conf.d/default.conf

# Le service ne tourne PAS en administrateur : l'image nginx-unprivileged tourne déjà
# avec l'utilisateur non-root « nginx » (uid 101). On lui donne les fichiers du build.
COPY --from=build --chown=nginx:nginx /app/dist /usr/share/nginx/html
USER nginx

EXPOSE 8080