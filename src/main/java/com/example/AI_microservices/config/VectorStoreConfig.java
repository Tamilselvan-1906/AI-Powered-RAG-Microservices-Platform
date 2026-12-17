package com.example.AI_microservices.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.io.File;

/**
 * In-process vector store backed by cosine similarity. When persistence is enabled the
 * store is loaded from disk on startup and snapshotted after every ingestion, which keeps
 * the demo usable across restarts (Docker volume locally, /tmp on Render).
 */
@Configuration
public class VectorStoreConfig {

    private static final Logger log = LoggerFactory.getLogger(VectorStoreConfig.class);

    @Bean
    public SimpleVectorStore vectorStore(
            EmbeddingModel embeddingModel,
            @Value("${app.vector-store.path:}") String storePath,
            @Value("${app.vector-store.persist:false}") boolean persist) {

        SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();
        if (persist && StringUtils.hasText(storePath)) {
            File file = new File(storePath);
            if (file.isFile() && file.length() > 0) {
                try {
                    store.load(file);
                    log.info("Loaded vector store snapshot from {}", file.getAbsolutePath());
                } catch (Exception e) {
                    log.warn("Could not load vector store snapshot '{}' ({}). Starting with an empty store.",
                            file.getAbsolutePath(), e.getMessage());
                }
            } else {
                log.info("No vector store snapshot found at {}; starting with an empty store.", file.getAbsolutePath());
            }
        }
        return store;
    }
}
