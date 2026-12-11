package com.example.moysklad.api.client.dto;

/**
 * State of a customer order, as returned by Remap when the order is requested with {@code expand=state}.
 *
 * @param name the human-readable state name, e.g. {@code Новый}
 */
public record RemapStateDto(
        String name) {
}
