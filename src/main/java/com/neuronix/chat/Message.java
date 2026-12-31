package com.neuronix.chat;

import com.neuronix.agent.AgentName;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Table(name = "messages")
@Getter
@NoArgsConstructor
public class Message {

    static final String USER = "USER";
    static final String ASSISTANT = "ASSISTANT";
    private static final int ROUTE_REASON_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @Column(nullable = false, length = 20)
    private String role;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MessageStatus status;

    /** Null for messages of the user and for answers from before there were agents. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AgentName agent;

    @Column(name = "route_reason", length = ROUTE_REASON_LENGTH)
    private String routeReason;

    @JdbcTypeCode(SqlTypes.JSON)
    private AnswerDetails details;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    private Message(Conversation conversation, String role, String content, MessageStatus status) {
        this.conversation = conversation;
        this.role = role;
        this.content = content;
        this.status = status;
        this.createdAt = LocalDateTime.now();
    }

    static Message question(Conversation conversation, String content) {
        return new Message(conversation, USER, content, MessageStatus.COMPLETED);
    }

    static Message runningAnswer(Conversation conversation) {
        return new Message(conversation, ASSISTANT, "", MessageStatus.RUNNING);
    }

    void finish(MessageStatus status, String content, AgentName agent, String routeReason, AnswerDetails details) {
        this.status = status;
        this.content = content.replace("\0", ""); // PostgreSQL cannot store it
        this.agent = agent;
        this.routeReason = routeReason == null || routeReason.length() <= ROUTE_REASON_LENGTH
                ? routeReason : routeReason.substring(0, ROUTE_REASON_LENGTH);
        this.details = details;
    }

    /** The answer is continued. Its text stays visible until there is a new one. */
    void markRunning() {
        this.status = MessageStatus.RUNNING;
    }

    /** For an answer whose server stopped before it could save anything. */
    void markInterrupted() {
        this.status = MessageStatus.INTERRUPTED;
    }
}
