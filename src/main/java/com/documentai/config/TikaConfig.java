package com.documentai.config;

import org.apache.tika.Tika;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TikaConfig {

    private static final int MAX_EXTRACTED_CHARS = 50_000;

    @Bean
    public Tika tika() {
        Tika tika = new Tika();
        tika.setMaxStringLength(MAX_EXTRACTED_CHARS);
        return tika;
    }
}
