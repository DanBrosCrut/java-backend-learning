package com.example.moysklad.api.client.dto;

import java.math.BigDecimal;

/**
 * One position row of {@code GET /entity/customerorder/{id}/positions}.
 *
 * @param quantity   the ordered quantity
 * @param price      the price per unit in the order currency
 * @param assortment the meta reference to the ordered product
 */
public record RemapOrderPositionRow(
        BigDecimal quantity,
        BigDecimal price,
        RemapMetaRefDto assortment) {
}
