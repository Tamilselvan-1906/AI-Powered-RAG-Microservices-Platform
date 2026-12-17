# ---- Build stage ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Cache dependencies separately from sources.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true

COPY src ./src
RUN mvn -B -DskipTests package

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre

# Quantized all-MiniLM-L6-v2 ONNX weights are baked into the image so a cold start
# never depends on Hugging Face being reachable. Docker's ADD handles the download.
ADD https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/main/onnx/model_quantized.onnx /app/models/model.onnx

RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app app \
    && mkdir -p /app/data \
    && chown -R app:app /app

WORKDIR /app
COPY --from=build /build/target/AI-microservices-*.jar /app/app.jar

USER app

ENV SPRING_PROFILES_ACTIVE=render \
    APP_DATA_DIR=/app/data \
    EMBEDDING_MODEL_PATH=file:/app/models/model.onnx \
    EMBEDDING_CACHE_DIR=/app/data/onnx-cache \
    VECTOR_STORE_PATH=/app/data/vector-store.json \
    VECTOR_STORE_PERSIST=true

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=65", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]
