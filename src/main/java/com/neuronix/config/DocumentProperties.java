package com.neuronix.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.documents")
public record DocumentProperties(int maxPerUser, int maxPages) {
}
