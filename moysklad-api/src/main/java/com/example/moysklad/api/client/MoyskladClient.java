package com.example.moysklad.api.client;

import com.example.moysklad.api.client.dto.RemapAssortmentResponse;
import com.example.moysklad.api.client.dto.RemapAssortmentRow;
import com.example.moysklad.api.client.dto.RemapCustomerOrderDetailsDto;
import com.example.moysklad.api.client.dto.RemapCustomerOrderDto;
import com.example.moysklad.api.client.dto.RemapCustomerOrderPositionsResponse;
import com.example.moysklad.api.client.dto.RemapCustomerOrderResponseDto;
import com.example.moysklad.api.client.dto.RemapOrderPositionRow;
import com.example.moysklad.api.client.dto.RemapStockCurrentRow;
import com.example.moysklad.api.config.MoyskladProperties;
import com.example.moysklad.api.exception.MoyskladApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Client for the MoySklad Remap 1.2 JSON API.
 * <p>
 * The assortment is read in pages of at most {@code moysklad.assortment-page-size} rows (1000 by default),
 * because Remap returns no more than 1000 rows per request. A single {@link #getAssortment()}
 * call returns the complete snapshot of the account catalog.
 * <p>
 * The current stock report can be requested in full or as a delta since a given instant. Remap rejects
 * {@code changedSince} together with {@code include=zeroLines}, so the delta request only sends
 * {@code changedSince}; zeroed products are already part of those changes.
 */
@Component
public class MoyskladClient {

    private static final Logger log = LoggerFactory.getLogger(MoyskladClient.class);

    private static final String ASSORTMENT_PATH = "/entity/assortment";
    private static final String CUSTOMER_ORDER_PATH = "/entity/customerorder";
    private static final String STOCK_CURRENT_PATH = "/report/stock/all/current";
    private static final String STOCK_TYPE_STOCK = "stock";
    private static final int ORDER_POSITIONS_LIMIT = 1000;

    /**
     * Remap interprets {@code changedSince} in the account timezone; the integration assumes the default
     * MoySklad timezone of Moscow.
     */
    private static final ZoneId MOYSKLAD_ZONE = ZoneId.of("Europe/Moscow");
    private static final DateTimeFormatter CHANGED_SINCE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(MOYSKLAD_ZONE);

    private final RestClient restClient;
    private final int assortmentPageSize;

    /**
     * Creates the client and configures it with the MoySklad base URL and bearer token.
     *
     * @param properties        the typed MoySklad configuration properties
     * @param restClientBuilder the Spring-managed RestClient builder
     */
    public MoyskladClient(MoyskladProperties properties, RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.token())
                .build();
        this.assortmentPageSize = properties.assortmentPageSize();
    }

    /**
     * Fetches the complete assortment catalog from the Remap 1.2 API.
     * <p>
     * Rows are requested in chunks of {@code assortmentPageSize} using {@code limit} and {@code offset};
     * fetching stops on an empty or partially filled page, which means the end of the catalog has been reached.
     *
     * @return the typed assortment response containing every row of the account catalog
     * @throws MoyskladApiException when any chunk request fails with an HTTP error (4xx or 5xx)
     */
    public RemapAssortmentResponse getAssortment() {
        List<RemapAssortmentRow> rows = new ArrayList<>();
        int offset = 0;

        while (true) {
            List<RemapAssortmentRow> pageRows = fetchAssortmentPage(offset);
            rows.addAll(pageRows);
            if (pageRows.size() < assortmentPageSize) {
                break;
            }
            offset += pageRows.size();
        }

        log.debug("Fetched {} assortment rows in chunks of {}", rows.size(), assortmentPageSize);
        return new RemapAssortmentResponse(List.copyOf(rows));
    }

    /**
     * Fetches the complete current stock report from the Remap 1.2 API ({@code /report/stock/all/current}).
     * <p>
     * The {@code stockType=stock} parameter makes MoySklad return the physical stock on hand
     * (not the accumulated movements of the extended report), which is the value shown in the catalog.
     *
     * @return one row per product with a non-zero current stock; empty when the account has no stock
     * @throws MoyskladApiException when the request fails with an HTTP error (4xx or 5xx)
     */
    public List<RemapStockCurrentRow> getCurrentStocks() {
        return fetchCurrentStocks(null);
    }

    /**
     * Fetches only the stock rows changed since the given instant.
     * <p>
     * The request adds {@code changedSince} in the {@code yyyy-MM-dd HH:mm:ss} format expected by Remap
     * (account timezone, Moscow is assumed). Remap rejects {@code changedSince} together with
     * {@code include=zeroLines} (error 1034), so the delta request does not send {@code include};
     * zeroed products are already returned as changes.
     *
     * @param changedSince the moment of the previous successful synchronization
     * @return one row per changed product
     * @throws MoyskladApiException when the request fails with an HTTP error (4xx or 5xx)
     */
    public List<RemapStockCurrentRow> getCurrentStocks(Instant changedSince) {
        return fetchCurrentStocks(Objects.requireNonNull(changedSince, "changedSince must not be null"));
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

    private List<RemapStockCurrentRow> fetchCurrentStocks(Instant changedSince) {
        try {
            List<RemapStockCurrentRow> rows = restClient.get()
                    .uri(uriBuilder -> buildCurrentStocksUri(uriBuilder, changedSince))
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<RemapStockCurrentRow>>() {
                    });
            return Optional.ofNullable(rows).orElse(List.of());
        } catch (HttpStatusCodeException ex) {
            throw currentStocksException(ex, changedSince);
        }
    }

    private static MoyskladApiException currentStocksException(HttpStatusCodeException ex, Instant changedSince) {
        String details = errorDetails(ex);
        log.error("MoySklad current stock report request failed with status {} (changedSince={}): {}",
                ex.getStatusCode().value(), changedSince, details);
        return new MoyskladApiException(
                "MoySklad current stock report request failed with status "
                        + ex.getStatusCode().value() + ": " + details,
                ex);
    }

    private static String errorDetails(HttpStatusCodeException ex) {
        return Optional.ofNullable(ex.getResponseBodyAsString())
                .filter(body -> !body.isBlank())
                .orElse("no response body");
    }

    private static URI buildCurrentStocksUri(UriBuilder uriBuilder, Instant changedSince) {
        UriBuilder builder = uriBuilder
                .path(STOCK_CURRENT_PATH)
                .queryParam("stockType", STOCK_TYPE_STOCK);
        if (changedSince != null) {
            builder.queryParam("changedSince", CHANGED_SINCE_FORMAT.format(changedSince));
        }
        return builder.build();
    }

    private List<RemapAssortmentRow> fetchAssortmentPage(int offset) {
        try {
            RemapAssortmentResponse page = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path(ASSORTMENT_PATH)
                            .queryParam("limit", assortmentPageSize)
                            .queryParam("offset", offset)
                            .build())
                    .retrieve()
                    .body(RemapAssortmentResponse.class);

            return Optional.ofNullable(page)
                    .map(RemapAssortmentResponse::rows)
                    .map(List::copyOf)
                    .orElse(List.of());
        } catch (HttpStatusCodeException ex) {
            String details = errorDetails(ex);
            log.error("MoySklad assortment request failed with status {} at offset {}: {}",
                    ex.getStatusCode().value(), offset, details);
            throw new MoyskladApiException(
                    "MoySklad assortment request failed with status " + ex.getStatusCode().value()
                            + " at offset " + offset + ": " + details,
                    ex);
        }
    }
}
