package com.neuronix.usage;

import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import com.neuronix.config.DocumentProperties;
import com.neuronix.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/** Counts AI tokens per user, so that nobody can run up the bill. Any 24 hours count, not the calendar day. */
@Service
@RequiredArgsConstructor
public class UsageService {

    private static final String LAST_DAY = " FROM usage_events WHERE user_id = ? AND created_at > now() - interval '1 day'";

    private final JdbcTemplate jdbc;
    private final UsageProperties limits;
    private final DocumentProperties documentLimits;

    record UsageResponse(long tokensUsed, long tokensPerDay, long messages, long documents, long maxDocuments) {
    }

    /** An answer that has started may go over the limit; the next one is refused. */
    public void requireTokensLeft(Long userId) {
        if (tokensUsed(userId) < limits.tokensPerDay()) {
            return;
        }
        long seconds = jdbc.queryForObject(
                "SELECT ceil(extract(epoch FROM min(created_at) + interval '1 day' - now()))::bigint" + LAST_DAY,
                Long.class, userId);
        throw new TooManyRequestsException("DAILY_LIMIT_REACHED",
                "You have reached the daily limit for AI answers. Try again later", Duration.ofSeconds(seconds));
    }

    /** Also forgets old entries. */
    public void add(Long userId, AgentName agent, TurnEvent.Usage usage) {
        jdbc.update("DELETE FROM usage_events WHERE user_id = ? AND created_at < now() - interval '30 days'", userId);
        jdbc.update("INSERT INTO usage_events (user_id, agent, input_tokens, output_tokens) VALUES (?, ?, ?, ?)",
                userId, agent == null ? null : agent.name(), usage.inputTokens(), usage.outputTokens());
    }

    UsageResponse get(Long userId) {
        return new UsageResponse(tokensUsed(userId), limits.tokensPerDay(),
                jdbc.queryForObject("SELECT count(*)" + LAST_DAY, Long.class, userId),
                jdbc.queryForObject("SELECT count(*) FROM documents WHERE user_id = ?", Long.class, userId),
                documentLimits.maxPerUser());
    }

    private long tokensUsed(Long userId) {
        return jdbc.queryForObject("SELECT coalesce(sum(input_tokens + output_tokens), 0)" + LAST_DAY,
                Long.class, userId);
    }
}
