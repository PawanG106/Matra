package com.matra.common;

import com.matra.ai.AiProviderException;
import com.matra.auth.EmailAlreadyExistsException;
import com.matra.auth.InvalidCredentialsException;
import com.matra.catalog.IngredientNotFoundException;
import com.matra.catalog.InvalidCatalogItemException;
import com.matra.grocery.DietaryPreferenceViolationException;
import com.matra.grocery.GroceryAccessDeniedException;
import com.matra.grocery.GroceryItemNotFoundException;
import com.matra.inventory.InvalidBatchStateException;
import com.matra.inventory.InventoryAccessDeniedException;
import com.matra.inventory.InventoryBatchNotFoundException;
import com.matra.meals.InsufficientInventoryException;
import com.matra.meals.InsufficientStockException;
import com.matra.meals.InvalidMealOptionException;
import com.matra.meals.MealLogAccessDeniedException;
import com.matra.meals.MealLogNotFoundException;
import com.matra.meals.MealSessionAccessDeniedException;
import com.matra.meals.MealSessionNotFoundException;
import com.matra.meals.MissingIdempotencyKeyException;
import com.matra.meals.ProfileRequiredException;
import com.matra.ratelimit.RateLimitExceededException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationErrors(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("error", HttpStatus.BAD_REQUEST.getReasonPhrase());
        body.put("message", "Validation failed");
        body.put("fieldErrors", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<Map<String, Object>> handleEmailAlreadyExists(EmailAlreadyExistsException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidCredentials(InvalidCredentialsException ex) {
        return buildErrorResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(IngredientNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleIngredientNotFound(IngredientNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InvalidCatalogItemException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidCatalogItem(InvalidCatalogItemException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(InventoryBatchNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleInventoryBatchNotFound(InventoryBatchNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InventoryAccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleInventoryAccessDenied(InventoryAccessDeniedException ex) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(InvalidBatchStateException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidBatchState(InvalidBatchStateException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ProfileRequiredException.class)
    public ResponseEntity<Map<String, Object>> handleProfileRequired(ProfileRequiredException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<Map<String, Object>> handleInsufficientStock(InsufficientStockException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(InsufficientInventoryException.class)
    public ResponseEntity<Map<String, Object>> handleInsufficientInventory(InsufficientInventoryException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(MissingIdempotencyKeyException.class)
    public ResponseEntity<Map<String, Object>> handleMissingIdempotencyKey(MissingIdempotencyKeyException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(MealSessionNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleMealSessionNotFound(MealSessionNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(MealSessionAccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleMealSessionAccessDenied(MealSessionAccessDeniedException ex) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(MealLogNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleMealLogNotFound(MealLogNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(MealLogAccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleMealLogAccessDenied(MealLogAccessDeniedException ex) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(InvalidMealOptionException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidMealOption(InvalidMealOptionException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(AiProviderException.class)
    public ResponseEntity<Map<String, Object>> handleAiProviderError(AiProviderException ex) {
        return buildErrorResponse(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler(DietaryPreferenceViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDietaryPreferenceViolation(DietaryPreferenceViolationException ex) {
        return buildErrorResponse(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    @ExceptionHandler(GroceryItemNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleGroceryItemNotFound(GroceryItemNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(GroceryAccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleGroceryAccessDenied(GroceryAccessDeniedException ex) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, Object>> handleRateLimitExceeded(RateLimitExceededException ex) {
        return buildErrorResponse(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
    }

    private ResponseEntity<Map<String, Object>> buildErrorResponse(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }
}
