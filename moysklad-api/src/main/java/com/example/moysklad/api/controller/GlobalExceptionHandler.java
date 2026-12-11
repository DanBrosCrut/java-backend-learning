package com.example.moysklad.api.controller;

import com.example.moysklad.api.dto.ErrorResponse;
import com.example.moysklad.api.exception.InvalidCatalogOptionException;
import com.example.moysklad.api.exception.InvalidPaginationException;
import com.example.moysklad.api.exception.MoyskladApiException;
import com.example.moysklad.api.exception.OrderConfigurationException;
import com.example.moysklad.api.exception.OrderNotFoundException;
import com.example.moysklad.api.exception.OrderValidationFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Centralized exception handling for the REST API.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Handles invalid pagination parameters.
     *
     * @param ex the exception describing the invalid parameter
     * @return a 400 response with a consistent error body
     */
    @ExceptionHandler(InvalidPaginationException.class)
    public ResponseEntity<ErrorResponse> handleInvalidPaginationException(InvalidPaginationException ex) {
        log.warn("Invalid pagination: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_PAGINATION", ex.getMessage()));
    }

    /**
     * Handles catalog options that cannot be resolved.
     *
     * @param ex the exception describing the invalid option
     * @return a 400 response with a consistent error body
     */
    @ExceptionHandler(InvalidCatalogOptionException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCatalogOptionException(InvalidCatalogOptionException ex) {
        log.warn("Invalid catalog option: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("INVALID_CATALOG_OPTION", ex.getMessage()));
    }

    /**
     * Handles failures raised by the MoySklad integration.
     *
     * @param ex the exception
     * @return a 502 response with a consistent error body
     */
    @ExceptionHandler(MoyskladApiException.class)
    public ResponseEntity<ErrorResponse> handleMoyskladApiException(MoyskladApiException ex) {
        log.error("MoySklad API error: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ErrorResponse("MOYSKLAD_ERROR", ex.getMessage()));
    }

    /**
     * Handles a request for a path or static resource that does not exist.
     *
     * @param ex the exception carrying the missing resource path
     * @return a 404 response with a consistent error body
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFoundException(NoResourceFoundException ex) {
        log.warn("Resource not found: {}", ex.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("NOT_FOUND", "Resource not found: " + ex.getResourcePath()));
    }

    /**
     * Handles an order that could not be created because stock is insufficient.
     *
     * @param ex the exception summarizing the failed positions
     * @return a 409 response with a consistent error body
     */
    @ExceptionHandler(OrderValidationFailedException.class)
    public ResponseEntity<ErrorResponse> handleOrderValidationFailedException(OrderValidationFailedException ex) {
        log.warn("Order validation failed: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorResponse("ORDER_VALIDATION_FAILED", ex.getMessage()));
    }

    /**
     * Handles missing organization or agent configuration for order creation.
     *
     * @param ex the exception describing the missing configuration
     * @return a 500 response with a consistent error body
     */
    @ExceptionHandler(OrderConfigurationException.class)
    public ResponseEntity<ErrorResponse> handleOrderConfigurationException(OrderConfigurationException ex) {
        log.error("Order creation is not configured: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("ORDER_CONFIGURATION_ERROR", ex.getMessage()));
    }

    /**
     * Handles a request for an order that does not exist in MoySklad.
     *
     * @param ex the exception carrying the unknown order ID
     * @return a 404 response with a consistent error body
     */
    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleOrderNotFoundException(OrderNotFoundException ex) {
        log.warn("Order not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse("ORDER_NOT_FOUND", ex.getMessage()));
    }

    /**
     * Handles request bodies that fail bean validation.
     *
     * @param ex the exception carrying the field errors
     * @return a 400 response with a consistent error body
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValidException(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " "
                        + Optional.ofNullable(error.getDefaultMessage()).orElse("is invalid"))
                .sorted()
                .collect(Collectors.joining("; "));
        String safeMessage = message.isBlank() ? "Validation failed" : message;
        log.warn("Request validation failed: {}", safeMessage);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_ERROR", safeMessage));
    }

    /**
     * Handles malformed or missing JSON request bodies.
     *
     * @param ex the exception
     * @return a 400 response with a consistent error body
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleHttpMessageNotReadableException(HttpMessageNotReadableException ex) {
        log.warn("Malformed request body: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse("VALIDATION_ERROR", "Malformed or missing JSON request body"));
    }

    /**
     * Handles any uncaught exception.
     * <p>
     * The internal exception details are logged with the stack trace but never exposed to the client,
     * so error responses stay generic and do not leak implementation details.
     *
     * @param ex the exception
     * @return a 500 response with a generic error code
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception ex) {
        log.error("Unexpected error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("INTERNAL_ERROR", "An unexpected error occurred"));
    }
}
