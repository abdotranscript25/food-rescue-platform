# ÉTAPE 1 : Build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
RUN mvn clean package -DskipTests

# ÉTAPE 2 : Runtime
FROM eclipse-temurin:21-jre-jammy
# ⬇️ AJOUT : Met à jour l'OS de base pour corriger les CVE système (Ubuntu)
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8087
ENTRYPOINT ["java", "-jar", "app.jar"]