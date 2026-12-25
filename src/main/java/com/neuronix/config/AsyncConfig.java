package com.neuronix.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String DOCUMENT_EXECUTOR = "documentExecutor";

    /** Two PDFs at a time keeps memory use low. Not the default executor, so emails never wait behind PDFs. */
    @Bean(name = DOCUMENT_EXECUTOR, defaultCandidate = false)
    public ThreadPoolTaskExecutor documentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("document-");
        return executor;
    }
}
