package com.example.AI_microservices.repository;

import com.example.AI_microservices.model.IngestedDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface IngestedDocumentRepository extends JpaRepository<IngestedDocument, Long> {

    Optional<IngestedDocument> findBySourceId(String sourceId);

    List<IngestedDocument> findAllByOrderByIngestedAtDesc();
}
