package com.skillproof.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Activates the typed configuration beans. */
@Configuration
@EnableConfigurationProperties({ ScoringProperties.class, StorageProperties.class })
public class AppConfig {
}
