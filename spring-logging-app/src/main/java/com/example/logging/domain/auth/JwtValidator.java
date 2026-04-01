package com.example.logging.domain.auth;

/**
 * Port: validates an incoming JWT token against all business rules.
 *
 * BR-01: token must be structurally valid
 * BR-02: token must not be expired
 * BR-04: token signature must be valid
 * BR-05: subject email must belong to the allowed domain
 *
 * Throws AuthenticationFailureException on any violation.
 */
public interface JwtValidator {

    /**
     * Validates the token against all BRs.
     * Throws AuthenticationFailureException if any rule fails.
     */
    void validate(String token);

    /**
     * Extracts and returns the subject (email) claim from the token.
     * Throws AuthenticationFailureException if the token is invalid or the claim is absent.
     */
    String extractEmail(String token);
}
