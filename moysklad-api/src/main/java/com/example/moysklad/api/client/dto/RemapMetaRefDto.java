package com.example.moysklad.api.client.dto;

/**
 * Wraps a Remap entity reference into the {@code {"meta": {...}}} shape required by
 * customer order payloads.
 *
 * @param meta the entity reference
 */
public record RemapMetaRefDto(
        RemapMetaDto meta) {
}
