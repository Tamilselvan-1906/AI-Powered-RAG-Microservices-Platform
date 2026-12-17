package com.example.AI_microservices.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "chat_messages")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false, length = 64)
    private String username;

    @Column(name = "conversation_id", nullable = false, length = 100)
    private String conversationId;

    @Lob
    @Column(name = "query_text", nullable = false)
    private String queryText;

    @Lob
    @Column(name = "response_text", nullable = false)
    private String responseText;

    @Column(name = "intent_used", nullable = false, length = 50)
    private String intentUsed;

    @Column(name = "provider_used", nullable = false, length = 50)
    private String providerUsed;

    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    public ChatMessage() {
    }

    public ChatMessage(String username, String conversationId, String queryText, String responseText,
                       String intentUsed, String providerUsed) {
        this.username = username;
        this.conversationId = conversationId;
        this.queryText = queryText;
        this.responseText = responseText;
        this.intentUsed = intentUsed;
        this.providerUsed = providerUsed;
        this.timestamp = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getConversationId() { return conversationId; }
    public String getQueryText() { return queryText; }
    public String getResponseText() { return responseText; }
    public String getIntentUsed() { return intentUsed; }
    public String getProviderUsed() { return providerUsed; }
    public Instant getTimestamp() { return timestamp; }
}
