package com.neuronix;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NeuronixBackendApplication {

    public static void main(String[] args) {
        // Timestamps are stored without a zone, so every server must agree on UTC.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(NeuronixBackendApplication.class, args);
    }
}
