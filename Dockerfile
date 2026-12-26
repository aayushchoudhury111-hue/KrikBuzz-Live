FROM node:22-alpine AS frontend-build
WORKDIR /src/frontend
COPY frontend/package*.json ./
RUN npm install
COPY frontend/src ./src
COPY frontend/pwa ./pwa
COPY frontend/public ./public
COPY frontend/index.html frontend/vite.config.ts frontend/tsconfig*.json ./
RUN npm run build
RUN test -s dist/sw.js && test -s dist/manifest.webmanifest && test -s dist/icon-192.png && test -s dist/icon-512.png

FROM maven:3.9-eclipse-temurin-21 AS backend-build
WORKDIR /src
COPY backend/pom.xml backend/pom.xml
COPY backend/src backend/src
COPY --from=frontend-build /src/frontend/dist /src/backend/src/main/resources/static
RUN mvn -f backend/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend-build /src/backend/target/krikbuzz-live-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
