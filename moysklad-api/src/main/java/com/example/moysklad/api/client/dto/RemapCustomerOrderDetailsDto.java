package com.example.moysklad.api.client.dto;

import java.math.BigDecimal;

/**
 * Customer order returned by the Remap API ({@code GET /entity/customerorder/{id}?expand=state}).
 *
 * @param id         the order UUID in MoySklad
 * @param name       the order number shown in the MoySklad UI
 * @param sum        the order total in the order currency
 * @param applicable whether the order is posted in MoySklad
 * @param created    the creation timestamp in the MoySklad account timezone
 * @param state      the expanded order state; {@code null} when no state is set
 */
public record RemapCustomerOrderDetailsDto(
        String id,
        String name,
        BigDecimal sum,
        Boolean applicable,
        String created,
        RemapStateDto state) {
}
