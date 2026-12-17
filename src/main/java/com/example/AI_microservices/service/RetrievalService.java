package com.example.AI_microservices.service;

import com.example.AI_microservices.model.SourceCitation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns nearest-neighbour search results into a numbered, source-attributed context block
 * and a list of {@link SourceCitation}s for the API response.
 */
@Service
public class RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);

    public record RetrievalResult(
            String contextText,
            List<SourceCitation> sources,
            double topScore,
            int chunksUsed
    ) {
        public static RetrievalResult empty() {
            return new RetrievalResult("", List.of(), 0.0, 0);
        }

        public boolean hasContext() {
            return !sources.isEmpty();
        }
    }

    private final DocumentIngestionService documentIngestionService;
    private final int topK;
    private final int maxContextChunks;

    public RetrievalService(
            DocumentIngestionService documentIngestionService,
            @Value("${app.rag.top-k:5}") int topK,
            @Value("${app.rag.max-context-chunks:5}") int maxContextChunks) {
        this.documentIngestionService = documentIngestionService;
        this.topK = Math.max(1, Math.min(topK, 20));
        this.maxContextChunks = Math.max(1, Math.min(maxContextChunks, topK));
    }

    public RetrievalResult retrieve(String query) {
        List<Document> results;
        try {
            results = documentIngestionService.search(query, topK);
        } catch (Exception e) {
            log.warn("Vector search failed for query: {}", e.getMessage());
            return RetrievalResult.empty();
        }
        if (results.isEmpty()) {
            return RetrievalResult.empty();
        }

        double topScore = results.get(0).getScore() != null ? results.get(0).getScore() : 0.0;
        List<SourceCitation> citations = new ArrayList<>();
        StringBuilder context = new StringBuilder();

        int used = 0;
        for (Document document : results) {
            if (used >= maxContextChunks) {
                break;
            }
            String text = document.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            used++;
            String sourceId = String.valueOf(document.getMetadata().getOrDefault("sourceId", "unknown"));
            int chunkIndex = toInt(document.getMetadata().get("chunkIndex"), used - 1);
            double score = document.getScore() != null ? document.getScore() : 0.0;

            citations.add(new SourceCitation(sourceId, chunkIndex, round(score), snippet(text, 220)));
            context.append('[').append(used).append("] (source: ").append(sourceId)
                    .append(", chunk ").append(chunkIndex)
                    .append(", score ").append(String.format(Locale.ROOT, "%.3f", score)).append(")\n")
                    .append(text.trim()).append("\n\n");
        }

        return new RetrievalResult(context.toString().trim(), List.copyOf(citations), round(topScore), used);
    }

    private static int toInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(value.toString());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return fallback;
    }

    private static double round(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private static String snippet(String text, int maxLength) {
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength) + "...";
    }
}
