package com.example.AI_microservices.repository;

import com.example.AI_microservices.model.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByUsernameAndConversationIdOrderByTimestampAscIdAsc(String username, String conversationId);

    Page<ChatMessage> findByUsernameOrderByTimestampDescIdDesc(String username, Pageable pageable);
}
