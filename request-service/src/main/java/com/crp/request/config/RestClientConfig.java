package com.crp.request.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Builds the HTTP client used to call Inventory Service.
 *
 * Timeouts matter in microservices: without them, a slow Inventory Service would make every Request Service
 * thread wait forever and the slowness would spread ("cascading failure").
 */
@Configuration
public class RestClientConfig {

    @Bean
    public RestClient inventoryRestClient(RestClient.Builder builder,
                                          @Value("${inventory.service.base-url}") String baseUrl,
                                          @Value("${inventory.service.connect-timeout-ms}") int connectTimeoutMs,
                                          @Value("${inventory.service.read-timeout-ms}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeoutMs);
        requestFactory.setReadTimeout(readTimeoutMs);
        return builder.baseUrl(baseUrl).requestFactory(requestFactory).build();
    }
}
