package com.example.logging.domain.auth;

import com.example.logging.exception.AuthenticationFailureException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtValidatorImplTest {

    private static final String SECRET         = "test-secret-must-be-at-least-32-bytes-long";
    private static final String ALLOWED_DOMAIN = "jeavio";
    private static final String VALID_EMAIL    = "kamlesh@jeavio.com";

    private SecretKey secretKey;
    private JwtValidatorImpl validator;

    @BeforeEach
    void setUp() {
        secretKey = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        validator = new JwtValidatorImpl(SECRET, ALLOWED_DOMAIN);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private String validToken(String email) {
        return Jwts.builder()
                .subject(email)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000L)) // +1 hour
                .signWith(secretKey)
                .compact();
    }

    private String expiredToken(String email) {
        return Jwts.builder()
                .subject(email)
                .issuedAt(new Date(System.currentTimeMillis() - 7_200_000L))   // -2 hours
                .expiration(new Date(System.currentTimeMillis() - 3_600_000L)) // -1 hour
                .signWith(secretKey)
                .compact();
    }

    private String tokenSignedWithDifferentKey() {
        SecretKey otherKey = Keys.hmacShaKeyFor(
                "completely-different-secret-key-for-tests-456".getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(VALID_EMAIL)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000L))
                .signWith(otherKey)
                .compact();
    }

    // ── BR-01 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("BR-01: well-formed JWT with valid claims passes validation")
    void test_BR01_ValidJwtTokenPassesValidation() {
        String token = validToken(VALID_EMAIL);

        // no exception expected
        validator.validate(token);
    }

    @Test
    @DisplayName("BR-01: malformed (non-JWT) string throws AUTHENTICATION_FAILURE")
    void test_BR01_MalformedTokenThrowsAuthenticationFailure() {
        assertThatThrownBy(() -> validator.validate("not.a.jwt"))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE");
    }

    @Test
    @DisplayName("BR-01: completely empty string throws AUTHENTICATION_FAILURE")
    void test_BR01_EmptyTokenThrowsAuthenticationFailure() {
        assertThatThrownBy(() -> validator.validate(""))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE");
    }

    @Test
    @DisplayName("BR-01: JWT missing subject claim throws AUTHENTICATION_FAILURE")
    void test_BR01_TokenWithoutSubjectThrowsAuthenticationFailure() {
        String token = Jwts.builder()
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000L))
                .signWith(secretKey)
                .compact();

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE");
    }

    // ── BR-02 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("BR-02: token within validity period passes validation")
    void test_BR02_NonExpiredTokenPassesValidation() {
        String token = validToken(VALID_EMAIL);

        // no exception expected — token is valid for 1 hour
        validator.validate(token);
    }

    @Test
    @DisplayName("BR-02: expired JWT throws AUTHENTICATION_FAILURE")
    void test_BR02_ExpiredTokenThrowsAuthenticationFailure() {
        String token = expiredToken(VALID_EMAIL);

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE")
                .hasMessageContaining("expired");
    }

    // ── BR-04 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("BR-04: token signed with correct key passes signature validation")
    void test_BR04_ValidSignaturePassesValidation() {
        String token = validToken(VALID_EMAIL);

        // no exception expected
        validator.validate(token);
    }

    @Test
    @DisplayName("BR-04: token signed with a different key throws AUTHENTICATION_FAILURE")
    void test_BR04_InvalidSignatureThrowsAuthenticationFailure() {
        String token = tokenSignedWithDifferentKey();

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE");
    }

    @Test
    @DisplayName("BR-04: tampered token payload throws AUTHENTICATION_FAILURE")
    void test_BR04_TamperedTokenThrowsAuthenticationFailure() {
        String original = validToken(VALID_EMAIL);

        // flip one character in the payload segment to break the signature
        String[] parts = original.split("\\.");
        String tampered = parts[0] + "." + parts[1] + "X" + "." + parts[2];

        assertThatThrownBy(() -> validator.validate(tampered))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE");
    }

    // ── BR-05 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("BR-05: email with @jeavio domain passes domain validation")
    void test_BR05_JeavioEmailPassesDomainValidation() {
        String token = validToken("user@jeavio.com");

        // no exception expected
        validator.validate(token);
    }

    @Test
    @DisplayName("BR-05: email without jeavio domain throws AUTHENTICATION_FAILURE")
    void test_BR05_NonJeavioEmailThrowsAuthenticationFailure() {
        String token = validToken("user@gmail.com");

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(AuthenticationFailureException.class)
                .hasMessageContaining("AUTHENTICATION_FAILURE")
                .hasMessageContaining("domain");
    }

    @Test
    @DisplayName("BR-05: extractEmail returns correct email from valid token")
    void test_BR05_ExtractEmailReturnsSubjectClaim() {
        String token = validToken(VALID_EMAIL);

        String extracted = validator.extractEmail(token);

        assertThat(extracted).isEqualTo(VALID_EMAIL);
    }
}
