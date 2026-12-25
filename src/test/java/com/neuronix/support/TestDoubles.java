package com.neuronix.support;

import com.neuronix.agent.AgentRunner;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestDoubles {

    @Bean
    @Primary
    public FakeEmbeddingModel fakeEmbeddingModel() {
        return new FakeEmbeddingModel();
    }

    @Bean
    @Primary
    public FakeAgents fakeAgents(@Qualifier("singleModelRunner") AgentRunner singleModel) {
        return new FakeAgents(singleModel);
    }

    @Bean
    @Primary
    public InMemoryStorage inMemoryStorage() {
        return new InMemoryStorage();
    }
}
