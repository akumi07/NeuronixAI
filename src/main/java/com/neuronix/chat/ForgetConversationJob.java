package com.neuronix.chat;

import com.neuronix.agent.AgentRunner;
import com.neuronix.job.JobConsumer;
import com.neuronix.job.JobType;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** After a conversation is deleted, the agents forget its unfinished task too. */
@Component
@RequiredArgsConstructor
class ForgetConversationJob implements JobConsumer {

    private static final Logger log = LoggerFactory.getLogger(ForgetConversationJob.class);

    private final AgentRunner agents;

    @Override
    public JobType type() {
        return JobType.FORGET_CONVERSATION;
    }

    @Override
    public void run(long conversationId) {
        agents.forget(conversationId);
    }

    @Override
    public void giveUp(long conversationId, Exception lastError) {
        log.error("The ai-service may still remember a task of deleted conversation {}", conversationId);
    }
}
