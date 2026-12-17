package com.example.AI_microservices.service;

import com.example.AI_microservices.model.ChatMessage;
import com.example.AI_microservices.repository.ChatMessageRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ChatHistoryService {

    private final ChatMessageRepository chatMessageRepository;

    public ChatHistoryService(ChatMessageRepository chatMessageRepository) {
        this.chatMessageRepository = chatMessageRepository;
    }

    public ChatMessage saveMessage(String username, String conversationId, String query, String response,
                                   String intent, String provider) {
        ChatMessage message = new ChatMessage(username, conversationId, query, response, intent, provider);
        return chatMessageRepository.save(message);
    }

    public List<ChatMessage> getConversationHistory(String username, String conversationId) {
        return chatMessageRepository.findByUsernameAndConversationIdOrderByTimestampAscIdAsc(username, conversationId);
    }

    public Page<ChatMessage> getUserHistory(String username, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 50));
        return chatMessageRepository.findByUsernameOrderByTimestampDescIdDesc(username, PageRequest.of(safePage, safeSize));
    }
}
