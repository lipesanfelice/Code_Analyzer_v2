# syntax=docker/dockerfile:1

# ---------------------------------------------------------------- build
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle gradle.properties ./
COPY gradle gradle
COPY app/build.gradle app/
RUN ./gradlew --no-daemon -q help
COPY app/src app/src
RUN ./gradlew --no-daemon -q bootJar -x test

# ---------------------------------------------------------------- execução
# JDK (e não JRE): o compilador Java é necessário para compilar os testes gerados.
FROM eclipse-temurin:21-jdk
RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 python3-pytest python3-coverage nodejs golang-go \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --uid 10001 analisador
COPY --from=build /src/app/build/libs/code-analyzer.jar /app/code-analyzer.jar

# O código enviado pelos usuários é executado dentro do contêiner, com um usuário sem privilégios.
USER analisador
ENV DIRETORIO_TRABALHO=/tmp/code-analyzer-workspace
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "/app/code-analyzer.jar"]
