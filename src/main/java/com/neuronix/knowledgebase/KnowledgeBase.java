package com.neuronix.knowledgebase;

import com.neuronix.document.entity.Document;
import com.neuronix.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Set;

/** A named group of a user's documents. */
@Entity
@Table(name = "knowledge_bases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class KnowledgeBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    /** For queries only. KnowledgeBaseRepository adds and removes documents directly. */
    @ManyToMany
    @JoinTable(name = "knowledge_base_documents",
            joinColumns = @JoinColumn(name = "knowledge_base_id"),
            inverseJoinColumns = @JoinColumn(name = "document_id"))
    private Set<Document> documents;

    KnowledgeBase(User user, String name, String description) {
        this.user = user;
        this.createdAt = Instant.now();
        update(name, description);
    }

    void update(String name, String description) {
        this.name = name.trim();
        this.description = description == null || description.isBlank() ? null : description.trim();
        this.updatedAt = Instant.now();
    }
}
