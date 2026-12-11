package com.example.moysklad.api.client;

import com.example.moysklad.api.client.dto.RemapCustomerOrderDetailsDto;
import com.example.moysklad.api.client.dto.RemapCustomerOrderDto;
import com.example.moysklad.api.client.dto.RemapCustomerOrderPositionsResponse;
import com.example.moysklad.api.client.dto.RemapCustomerOrderResponseDto;
import com.example.moysklad.api.client.dto.RemapOrderPositionRow;
import com.example.moysklad.api.config.MoyskladProperties;
import com.example.moysklad.api.exception.MoyskladApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

/**
 * Client for customer orders in the MoySklad Remap 1.2 API.
 * <p>
 * Covers creation ({@code POST /entity/customerorder}), reading with the state expanded
 * ({@code GET /entity/customerorder/{id}?expand=state}) and reading the positions
 * ({@code GET /entity/customerorder/{id}/positions}).
 */
@Component
public class CustomerOrderClient {

    private static final Logger log = LoggerFactory.getLogger(CustomerOrderClient.class);

    private static final String CUSTOMER_ORDER_PATH = "/entity/customerorder";
    private static final int ORDER_POSITIONS_LIMIT = 1000;

    private final RestClient restClient;

    /**
     * Creates the client and configures it with the MoySklad base URL and bearer token.
     *
     * @param properties        the typed MoySklad configuration properties
     * @param restClientBuilder the Spring-managed RestClient builder
     */
    public CustomerOrderClient(MoyskladProperties properties, RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.token())
                .build();
    }

    /**
     * Creates a customer order in the Remap 1.2 API ({@code POST /entity/customerorder}).
     * <p>
     * The payload references the organization, the agent and the ordered products through
     * meta links. On an HTTP error the upstream status and response body are logged and
     * wrapped into a {@link MoyskladApiException}.
     *
     * @param order the customer order payload
     * @return the created order with its ID, number and sum
     * @throws MoyskladApiException when the request fails with an HTTP error (4xx or 5xx)
     */
    public RemapCustomerOrderResponseDto createCustomerOrder(RemapCustomerOrderDto order) {
        try {
            return restClient.post()
                    .uri(CUSTOMER_ORDER_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(order)
                    .retrieve()
                    .body(RemapCustomerOrderResponseDto.class);
        } catch (HttpStatusCodeException ex) {
            String details = errorDetails(ex);
            log.error("MoySklad customer order creation failed with status {}: {}",
                    ex.getStatusCode().value(), details);
            throw new MoyskladApiException(
                    "MoySklad customer order creation failed with status "
                            + ex.getStatusCode().value() + ": " + details,
                    ex);
        }
    }

    /**
     * Fetches a customer order by ID with its state expanded ({@code GET /entity/customerorder/{id}}).
     *
     * @param id the order UUID in MoySklad
     * @return the order, or empty when MoySklad responds with 404
     * @throws MoyskladApiException when the request fails with any other HTTP error
     */
    public Optional<RemapCustomerOrderDetailsDto> findCustomerOrder(String id) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path(CUSTOMER_ORDER_PATH + "/{id}")
                            .queryParam("expand", "state")
                            .build(id))
                    .retrieve()
                    .body(RemapCustomerOrderDetailsDto.class));
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode().value() == 404) {
                log.warn("MoySklad customer order {} not found", id);
                return Optional.empty();
            }
            throw orderRequestException("customer order request", ex, id);
        }
    }

    /**
     * Fetches the positions of a customer order ({@code GET /entity/customerorder/{id}/positions}).
     *
     * @param id the order UUID in MoySklad
     * @return the order positions; empty when the order has no positions
     * @throws MoyskladApiException when the request fails with an HTTP error
     */
    public List<RemapOrderPositionRow> getCustomerOrderPositions(String id) {
        try {
            RemapCustomerOrderPositionsResponse response = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path(CUSTOMER_ORDER_PATH + "/{id}/positions")
                            .queryParam("limit", ORDER_POSITIONS_LIMIT)
                            .build(id))
                    .retrieve()
                    .body(RemapCustomerOrderPositionsResponse.class);
            return Optional.ofNullable(response)
                    .map(RemapCustomerOrderPositionsResponse::rows)
                    .orElseGet(List::of);
        } catch (HttpStatusCodeException ex) {
            throw orderRequestException("customer order positions request", ex, id);
        }
    }

    private static MoyskladApiException orderRequestException(String request, HttpStatusCodeException ex,
                                                              String id) {
        String details = errorDetails(ex);
        log.error("MoySklad {} failed for order {} with status {}: {}",
                request, id, ex.getStatusCode().value(), details);
        return new MoyskladApiException(
                "MoySklad " + request + " failed for order " + id
                        + " with status " + ex.getStatusCode().value() + ": " + details,
                ex);
    }

    private static String errorDetails(HttpStatusCodeException ex) {
        return Optional.ofNullable(ex.getResponseBodyAsString())
                .filter(body -> !body.isBlank())
                .orElse("no response body");
    }
}
