package com.documentai;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(
        basePackages = {
                "com.documentai.service",
                "com.documentai.repository",
                "com.documentai.config"
        },
        excludeFilters = {
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.documentai\\.config\\.(SecurityConfig|Jwt.*)"
                )
        }
)
public class DocumentaiWorkerApplication {
}