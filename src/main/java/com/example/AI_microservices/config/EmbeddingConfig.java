package com.example.AI_microservices.config;

import com.example.AI_microservices.embedding.OnnxEmbeddingModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.io.IOException;

/**
 * Local ONNX embedding model (all-MiniLM-L6-v2, quantized) - no embedding API key and
 * no per-token cost. See {@link OnnxEmbeddingModel} for the runtime details.
 *
 * <p>Tests set {@code app.embedding.provider=deterministic} and supply a lightweight
 * bag-of-words model so the suite runs offline without the ONNX weights.</p>
 */
@Configuration
public class EmbeddingConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingConfig.class);

    @Bean
    @ConditionalOnProperty(name = "app.embedding.provider", havingValue = "onnx", matchIfMissing = true)
    public EmbeddingModel embeddingModel(
            @Value("${app.embedding.tokenizer-resource}") Resource tokenizerResource,
            @Value("${app.embedding.model-resource}") Resource modelResource,
            @Value("${app.embedding.cache-dir:}") String cacheDir,
            @Value("${app.embedding.max-length:256}") int maxLength) throws IOException, ai.onnxruntime.OrtException {

        log.info("Configuring local ONNX embedding model from {}", modelResource.getDescription());
        return new OnnxEmbeddingModel(tokenizerResource, modelResource, cacheDir, maxLength);
    }
}
