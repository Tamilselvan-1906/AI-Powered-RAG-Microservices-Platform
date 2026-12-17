package com.example.AI_microservices.model;

public enum Intent {
    /** Question needs grounding in ingested documents. */
    RAG_QUERY,
    /** General question answered directly by the LLM. */
    DIRECT_LLM
}
