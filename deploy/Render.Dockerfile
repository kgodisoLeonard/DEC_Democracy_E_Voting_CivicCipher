FROM node:22-alpine AS ui
WORKDIR /ui
COPY frontend/package.json ./
COPY frontend/scripts ./scripts
COPY frontend/src ./src
RUN npm run check && npm run build

FROM maven:3.9.9-eclipse-temurin-21 AS api
WORKDIR /api
COPY backend/pom.xml ./
COPY backend/src ./src
RUN mvn -B package && java -ea -cp target/classes:target/test-classes org.civiccipher.CoreTests

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends nginx apache2-utils curl \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL https://supabase-downloads.s3-ap-southeast-1.amazonaws.com/prod/ssl/prod-ca-2021.crt -o /etc/supabase-ca.crt \
    && echo '700723581420dd1ac98fd7e9ac529f0ef210eadcaf87fc868a3ad7d114c2f3b7  /etc/supabase-ca.crt' | sha256sum -c -
WORKDIR /app
COPY --from=api /api/target/dec-api.jar ./
COPY --from=ui /ui/dist/ /usr/share/nginx/html/
COPY frontend/nginx.conf ./site.conf
COPY deploy/render-start.sh ./
RUN sed -i 's/\r$//' render-start.sh
USER www-data
ENTRYPOINT ["/bin/bash","/app/render-start.sh"]
