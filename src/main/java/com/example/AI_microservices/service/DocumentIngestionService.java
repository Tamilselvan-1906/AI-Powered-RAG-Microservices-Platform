package com.example.AI_microservices.service;

import com.example.AI_microservices.model.IngestedDocument;
import com.example.AI_microservices.repository.IngestedDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    public record IngestionOutcome(String sourceId, int chunksCreated, int characters, boolean replaced) {}

    private final SimpleVectorStore vectorStore;
    private final IngestedDocumentRepository catalogRepository;
    private final TokenTextSplitter splitter;
    private final int maxContentCharacters;
    private final int defaultTopK;
    private final String vectorStorePath;
    private final boolean persistVectorStore;

    public DocumentIngestionService(
            SimpleVectorStore vectorStore,
            IngestedDocumentRepository catalogRepository,
            @Value("${app.rag.chunk-size-tokens:60}") int chunkSizeTokens,
            @Value("${app.rag.max-content-characters:200000}") int maxContentCharacters,
            @Value("${app.rag.top-k:5}") int defaultTopK,
            @Value("${app.vector-store.path:}") String vectorStorePath,
            @Value("${app.vector-store.persist:false}") boolean persistVectorStore) {

        this.vectorStore = vectorStore;
        this.catalogRepository = catalogRepository;
        this.splitter = TokenTextSplitter.builder()
                .withChunkSize(Math.max(20, chunkSizeTokens))
                .withMinChunkSizeChars(80)
                .withMinChunkLengthToEmbed(5)
                .withMaxNumChunks(10000)
                .withKeepSeparator(true)
                .build();
        this.maxContentCharacters = Math.max(1000, maxContentCharacters);
        this.defaultTopK = Math.max(1, defaultTopK);
        this.vectorStorePath = vectorStorePath;
        this.persistVectorStore = persistVectorStore;
    }

    /**
     * Chunks, embeds and stores a document. Re-ingesting an existing sourceId replaces its
     * previous chunks, which keeps updates idempotent.
     */
    public synchronized IngestionOutcome ingest(String rawContent, String rawSourceId, String username) {
        if (!StringUtils.hasText(rawContent)) {
            throw new IllegalArgumentException("content must not be blank");
        }
        if (!StringUtils.hasText(rawSourceId)) {
            throw new IllegalArgumentException("sourceId must not be blank");
        }

        String content = rawContent.trim();
        String sourceId = rawSourceId.trim();
        if (content.length() > maxContentCharacters) {
            throw new IllegalArgumentException("content must be at most " + maxContentCharacters + " characters");
        }
        if (sourceId.length() > 200) {
            throw new IllegalArgumentException("sourceId must be at most 200 characters");
        }

        boolean replaced = catalogRepository.findBySourceId(sourceId).isPresent();

        Document rawDocument = new Document(content, java.util.Map.of("sourceId", sourceId));
        List<Document> rawChunks = splitter.apply(List.of(rawDocument));
        List<Document> chunks = new ArrayList<>();
        int chunkIndex = 0;
        String ingestedAt = Instant.now().toString();
        for (Document chunk : rawChunks) {
            if (!StringUtils.hasText(chunk.getText())) {
                continue;
            }
            chunks.add(Document.builder()
                    .text(chunk.getText().trim())
                    .metadata("sourceId", sourceId)
                    .metadata("chunkIndex", chunkIndex++)
                    .metadata("ingestedAt", ingestedAt)
                    .build());
        }
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("content did not produce any indexable text");
        }

        // Replace any previous version of this source document.
        try {
            vectorStore.delete(new FilterExpressionBuilder().eq("sourceId", sourceId).build());
        } catch (Exception e) {
            log.debug("No previous chunks removed for sourceId={} ({})", sourceId, e.getMessage());
        }
        vectorStore.add(chunks);

        try {
            persistSnapshot();
        } catch (Exception e) {
            log.warn("Vector store snapshot could not be written after ingesting '{}': {}", sourceId, e.getMessage());
        }

        String ingestedBy = StringUtils.hasText(username) ? username : "system";
        Instant now = Instant.now();
        catalogRepository.findBySourceId(sourceId)
                .ifPresentOrElse(
                        doc -> doc.update(chunks.size(), content.length(), ingestedBy, now),
                        () -> catalogRepository.save(new IngestedDocument(sourceId, chunks.size(), content.length(), ingestedBy, now)));

        log.info("Ingested '{}' into {} chunks ({} chars, replaced={})",
                sourceId, chunks.size(), content.length(), replaced);
        return new IngestionOutcome(sourceId, chunks.size(), content.length(), replaced);
    }

    public List<Document> search(String query, int topK) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        int safeTopK = Math.max(1, Math.min(topK, 20));
        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(safeTopK)
                .similarityThreshold(0.0)
                .build();
        List<Document> results = vectorStore.similaritySearch(request);
        return results == null ? List.of() : results;
    }

    public List<Document> search(String query) {
        return search(query, defaultTopK);
    }

    public List<IngestedDocument> listDocuments() {
        return catalogRepository.findAllByOrderByIngestedAtDesc();
    }

    private void persistSnapshot() {
        if (!persistVectorStore || !StringUtils.hasText(vectorStorePath)) {
            return;
        }
        try {
            Path target = Path.of(vectorStorePath).toAbsolutePath().normalize();
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            vectorStore.save(temp.toFile());
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicMoveUnsupported) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            log.debug("Persisted vector store snapshot to {}", target);
        } catch (Exception e) {
            throw new IllegalStateException("Could not persist vector store to " + vectorStorePath, e);
        }
    }

    /** Ensures the target directory exists (used by configuration checks and tests). */
    static File ensureParentDirectory(File file) {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Could not create directory " + parent);
        }
        return file;
    }
}
