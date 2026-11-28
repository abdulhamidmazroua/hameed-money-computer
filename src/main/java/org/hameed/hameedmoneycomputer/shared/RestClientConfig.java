package org.hameed.hameedmoneycomputer.shared;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class RestClientConfig {

    /** For the LLM classifier, which posts to the absolute URL in config.json. Market data uses {@link HttpFetcher}. */
    @Bean
    public RestClient restClient() {
        return RestClient.builder().build();
    }

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper();
    }
}
