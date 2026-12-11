# syntax=docker/dockerfile:1.7

# ---------- Étape 1 : compilation ----------
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /app
COPY pom.xml .
# Le cache Maven est conservé entre deux constructions (BuildKit) : les dépendances ne sont pas retéléchargées
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q clean package -DskipTests

# ---------- Étape 2 : image d'exécution (légère, sans Maven ni JDK) ----------
FROM eclipse-temurin:21-jre-jammy

# Mise à jour des paquets système pour corriger les CVE OS (dont CVE-2026-136270 sur glibc/locales)
RUN apt-get update \
 && apt-get upgrade -y --no-install-recommends \
 && rm -rf /var/lib/apt/lists/*

# Le service ne tourne PAS en administrateur : un attaquant qui prendrait la main sur l'application n'aurait que les droits de « app »
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

WORKDIR /app
COPY --from=build --chown=app:app /app/target/*.jar app.jar
# Dossier des images envoyées par les marchands (à monter sur un volume pour qu'elles survivent aux redéploiements)
RUN mkdir -p /app/uploads && chown app:app /app/uploads
ENV APP_UPLOAD_DIR=/app/uploads
VOLUME ["/app/uploads"]

USER app
EXPOSE 8087

# Mémoire : la JVM s'adapte à la limite du conteneur ; arrêt net en cas de manque de mémoire (le conteneur redémarre proprement)
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]