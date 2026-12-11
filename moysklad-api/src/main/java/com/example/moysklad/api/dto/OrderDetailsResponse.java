package com.example.moysklad.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/**
 * Response DTO for {@code GET /api/orders/{id}} — a customer order stored in MoySklad.
 *
 * @param id         the order UUID in MoySklad
 * @param name       the order number shown in the MoySklad UI
 * @param sum        the order total in the order currency
 * @param applicable whether the order is posted in MoySklad
 * @param status     the order state name, e.g. {@code Новый}; {@code null} when no state is set
 * @param created    the creation timestamp in the MoySklad account timezone
 * @param positions  the order positions
 */
@Schema(description = "A customer order stored in MoySklad with its positions and state")
public record OrderDetailsResponse(
        @Schema(description = "Order UUID in MoySklad", example = "5aec8ab5-2a3d-4b17-9f22-abc123def456")
        String id,

        @Schema(description = "Order number in MoySklad", example = "00001")
        String name,

        @Schema(description = "Order total in the order currency", example = "78012.98")
        BigDecimal sum,

        @Schema(description = "Whether the order is posted in MoySklad", example = "true")
        boolean applicable,

        @Schema(description = "Order state name", example = "Новый", nullable = true)
        String status,

        @Schema(description = "Creation timestamp in the MoySklad account timezone",
                example = "2026-12-11 02:44:43.463")
        String created,

        @Schema(description = "Order positions")
        List<Position> positions) {

    /**
     * One position of the order.
     *
     * @param productId the ordered product UUID
     * @param quantity  the ordered quantity
     * @param price     the price per unit in the order currency
     */
    @Schema(description = "One position of the order")
    public record Position(
            @Schema(description = "Product UUID in MoySklad",
                    example = "8ebe5c85-d3d7-11f1-0a80-071d0000843e")
            String productId,

            @Schema(description = "Ordered quantity", example = "2")
            BigDecimal quantity,

            @Schema(description = "Price per unit in the order currency", example = "44249.23")
            BigDecimal price) {
    }
}
