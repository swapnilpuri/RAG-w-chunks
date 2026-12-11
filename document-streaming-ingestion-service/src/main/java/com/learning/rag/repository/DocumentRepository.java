package com.learning.rag.repository;

import com.learning.rag.entity.Document;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DocumentRepository extends JpaRepository<Document, String> {
    // HD-05 (Batch 2B): a filename can belong to several documents (changed content); identity is the hash.
    List<Document> findByFilenameOrderByIngestedAtAsc(String filename);

    Optional<Document> findByContentHash(String contentHash);
}