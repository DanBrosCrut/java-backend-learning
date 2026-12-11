package com.example.moysklad.api.client.dto;

import java.util.List;

/**
 * Positions page returned by {@code GET /entity/customerorder/{id}/positions}.
 *
 * @param rows the order positions
 */
public record RemapCustomerOrderPositionsResponse(
        List<RemapOrderPositionRow> rows) {
}
