package com.example.AI_microservices.service;

import com.example.AI_microservices.model.Intent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Hybrid RAG-vs-direct-LLM router:
 * <ol>
 *   <li>A local embedding search runs first. If the best chunk clears the configured
 *       similarity floor, the query is grounded in the knowledge base (RAG_QUERY).</li>
 *   <li>Otherwise general-knowledge patterns/keywords route straight to the model
 *       (DIRECT_LLM), and anything else falls back to DIRECT_LLM rather than sending
 *       irrelevant context to the model.</li>
 * </ol>
 */
@Service
public class IntentClassificationService {

    private static final Logger log = LoggerFactory.getLogger(IntentClassificationService.class);

    private static final List<Pattern> GENERAL_PATTERNS = List.of(
            Pattern.compile("^who\\s+(is|was|are|were)\\s+(the\\s+)?(current|present|former|past|first|last|next)?\\s*(prime minister|president|king|queen|ruler|leader|minister|mayor|governor|chief|head|ceo|founder|inventor|author)"),
            Pattern.compile("^what\\s+(is|was)\\s+(the\\s+)?(capital|population|currency|language|flag|national|largest|smallest|deepest|highest|longest|oldest|newest)"),
            Pattern.compile("^when\\s+(did|was|were)\\s+"),
            Pattern.compile("^where\\s+(is|was|are|were)\\s+"),
            Pattern.compile("^how\\s+(old|tall|big|far|deep|wide)\\s+(is|was|are|were)\\s+"),
            Pattern.compile("^which\\s+(country|city|state|planet|river|mountain|ocean|continent|language|animal|bird|tree|flower)"),
            Pattern.compile("^why\\s+(did|is|was|are|were|do|does|can|could|would|should)\\s+"),
            Pattern.compile("^(tell me|give me|share|explain)\\s+(a|an|the|some|any)\\s+(joke|fact|story|poem|riddle|definition)"),
            Pattern.compile("^(hi|hello|hey|how are you|how r u|what's up|good morning|good evening)\\b")
    );

    private static final Set<String> GENERAL_WORDS = Set.of(
            "capital", "population", "currency", "planet", "continent", "ocean", "mountain",
            "invented", "discovered", "weather", "forecast", "synonym", "antonym", "translate",
            "recipe", "ingredient", "cuisine", "movie", "actor", "actress", "singer", "album",
            "novel", "poet", "sports", "tournament", "joke", "riddle", "trivia"
    );

    private final RetrievalService retrievalService;
    private final double similarityFloor;

    public IntentClassificationService(
            RetrievalService retrievalService,
            @Value("${app.rag.similarity-floor:0.35}") double similarityFloor) {
        this.retrievalService = retrievalService;
        this.similarityFloor = similarityFloor;
    }

    public Intent classify(String query) {
        if (query == null || query.isBlank()) {
            return Intent.DIRECT_LLM;
        }
        String normalized = query.trim();

        // 1. Grounded questions: a strong semantic match always wins, even if the
        //    question looks like a general-knowledge query.
        RetrievalService.RetrievalResult retrieval = retrievalService.retrieve(normalized);
        double topScore = retrieval.topScore();
        if (retrieval.hasContext() && topScore >= similarityFloor) {
            log.debug("Intent=RAG_QUERY (topScore={} >= floor={})", topScore, similarityFloor);
            return Intent.RAG_QUERY;
        }

        // 2. No sufficiently relevant document context: direct LLM for general queries.
        if (isGeneralQuery(normalized)) {
            log.debug("Intent=DIRECT_LLM (general query, topScore={})", topScore);
            return Intent.DIRECT_LLM;
        }

        // 3. Unmatched query below the retrieval floor: answer directly without
        //    polluting the prompt with weak/irrelevant chunks.
        log.debug("Intent=DIRECT_LLM (no relevant documents, topScore={}, floor={})", topScore, similarityFloor);
        return Intent.DIRECT_LLM;
    }

    private boolean isGeneralQuery(String query) {
        String lower = query.toLowerCase();
        for (Pattern pattern : GENERAL_PATTERNS) {
            if (pattern.matcher(lower).find()) {
                return true;
            }
        }
        for (String word : GENERAL_WORDS) {
            if (Pattern.compile("\\b" + Pattern.quote(word) + "\\b").matcher(lower).find()) {
                return true;
            }
        }
        return false;
    }
}
