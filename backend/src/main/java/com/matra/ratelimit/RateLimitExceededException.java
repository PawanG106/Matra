package com.matra.ratelimit;

/**
 * Thrown when a user exceeds a production daily rate limit for an AI-backed endpoint.
 */
public class RateLimitExceededException extends RuntimeException {

    public RateLimitExceededException(String message) {
        super(message);
    }
}
