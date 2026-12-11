package com.example.moysklad.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.web.client.RestClient;

/**
 * Configuration of the {@link RestClient.Builder} used by the Remap clients.
 * <p>
 * Spring Boot no longer auto-registers a {@code RestClient.Builder} bean in this setup,
 * so the application declares it explicitly. The bean is a prototype: each client configures
 * its own builder with the base URL and the bearer token, so one client cannot change the
 * defaults of another. The builder is also what {@code MockRestServiceServer} binds to in tests.
 */
@Configuration(proxyBeanMethods = false)
public class RestClientConfig {

    /**
     * Creates a fresh {@link RestClient.Builder} for every injection point.
     *
     * @return a fresh RestClient builder
     */
    @Bean
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }
}
