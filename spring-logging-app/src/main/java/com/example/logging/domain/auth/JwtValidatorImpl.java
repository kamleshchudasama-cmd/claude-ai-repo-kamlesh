package com.example.logging.domain.auth;

import com.example.logging.exception.AuthenticationFailureException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

/**
 * Domain service implementing all JWT validation business rules.
 *
 * BR-01: token must parse as a valid signed JWT
 * BR-02: token expiry is verified automatically by the JJWT parser
 * BR-04: signature is verified using the configured HMAC-SHA secret
 * BR-05: subject must be an email whose domain contains the allowed domain value
 */
@Component
public class JwtValidatorImpl implements JwtValidator {

    private final SecretKey secretKey;
    private final String allowedDomain;

    public JwtValidatorImpl(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.allowed-domain}") String allowedDomain) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.allowedDomain = allowedDomain;
    }

    /**
     * BR-01, BR-02, BR-04: structural, expiry, and signature validation happen
     * inside extractEmail via the JJWT parser.
     * BR-05: domain check is applied after a successful parse.
     */
    @Override
    public void validate(String token) {
        String email = extractEmail(token);

        // BR-05: subject email must contain the allowed domain (e.g. @jeavio)
        if (!email.contains("@" + allowedDomain)) {
            throw new AuthenticationFailureException(
                    "AUTHENTICATION_FAILURE: email domain not permitted");
        }
    }

    /**
     * Parses the token and extracts the subject claim.
     * JJWT verifies the signature (BR-04) and expiry (BR-02) automatically.
     * A missing or blank subject triggers BR-01 failure.
     */
    @Override
    public String extractEmail(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String email = claims.getSubject();
            if (email == null || email.isBlank()) {
                throw new AuthenticationFailureException(
                        "AUTHENTICATION_FAILURE: JWT is missing subject (email) claim");
            }
            return email;

        } catch (ExpiredJwtException ex) {
            // BR-02: token validity period has elapsed
            throw new AuthenticationFailureException(
                    "AUTHENTICATION_FAILURE: JWT token has expired", ex);
        } catch (JwtException ex) {
            // BR-01 / BR-04: malformed token or invalid signature
            throw new AuthenticationFailureException(
                    "AUTHENTICATION_FAILURE: invalid JWT token", ex);
        } catch (IllegalArgumentException ex) {
            // BR-01: JJWT raises IllegalArgumentException for null/empty input
            throw new AuthenticationFailureException(
                    "AUTHENTICATION_FAILURE: JWT token must not be null or empty", ex);
        }
    }
}
