package com.example.class_fund.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebConfig.class);

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        try {
            registry.addResourceHandler("/css/**")
                    .addResourceLocations("classpath:/templates/css/");
            registry.addResourceHandler("/js/**")
                    .addResourceLocations("classpath:/templates/js/");
        } catch (RuntimeException e) {
            log.error("Failed to register css/js resource handlers", e);
            throw e;
        }
    }
}