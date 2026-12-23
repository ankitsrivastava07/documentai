/*

package com.documentai.config;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenAiSdkConfig {

    @Value("${OPEN_API_KEY:}")
    private String openApiKey;

    @Bean
    public OpenAIClient openAIClient() {
        if (openApiKey == null || openApiKey.isBlank()) {
            throw new IllegalStateException(
                    "OPENAI_API_KEY environment variable is missing"
            );
        }

        return OpenAIOkHttpClient.builder()
                .apiKey(openApiKey)
                .build();
    }
}
*/
