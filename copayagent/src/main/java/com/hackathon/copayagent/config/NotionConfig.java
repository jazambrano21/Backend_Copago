package com.hackathon.copayagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "notion")
public class NotionConfig {
    private String token;
    private Database database;

    @Data
    public static class Database {
        private String policies;
        private String hospitals;
    }
}
