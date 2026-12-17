package com.example.AI_microservices.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(name = "ingested_documents", uniqueConstraints = @UniqueConstraint(name = "uk_ingested_documents_source", columnNames = "source_id"))
public class IngestedDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_id", nullable = false, length = 200)
    private String sourceId;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "char_count", nullable = false)
    private int charCount;

    @Column(name = "ingested_by", nullable = false, length = 64)
    private String ingestedBy;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    protected IngestedDocument() {
    }

    public IngestedDocument(String sourceId, int chunkCount, int charCount, String ingestedBy, Instant ingestedAt) {
        this.sourceId = sourceId;
        this.chunkCount = chunkCount;
        this.charCount = charCount;
        this.ingestedBy = ingestedBy;
        this.ingestedAt = ingestedAt;
    }

    public void update(int chunkCount, int charCount, String ingestedBy, Instant ingestedAt) {
        this.chunkCount = chunkCount;
        this.charCount = charCount;
        this.ingestedBy = ingestedBy;
        this.ingestedAt = ingestedAt;
    }

    public Long getId() { return id; }
    public String getSourceId() { return sourceId; }
    public int getChunkCount() { return chunkCount; }
    public int getCharCount() { return charCount; }
    public String getIngestedBy() { return ingestedBy; }
    public Instant getIngestedAt() { return ingestedAt; }
}
