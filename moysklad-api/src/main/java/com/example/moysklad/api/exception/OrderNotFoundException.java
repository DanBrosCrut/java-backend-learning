package com.example.moysklad.api.exception;

/**
 * Thrown when a customer order with the requested ID does not exist in MoySklad.
 */
public class OrderNotFoundException extends RuntimeException {

    /**
     * Creates the exception for the requested order ID.
     *
     * @param id the order UUID that was not found
     */
    public OrderNotFoundException(String id) {
        super("Customer order not found: " + id);
    }
}
