package com.example.logging.adapter.in.http;

import com.example.logging.domain.auth.JwtValidator;
import com.example.logging.exception.AuthenticationFailureException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthenticationFilterTest {

    @Mock
    private JwtValidator jwtValidator;

    @Mock
    private FilterChain filterChain;

    private AuthenticationFilter filter;

    private MockHttpServletRequest  request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        filter   = new AuthenticationFilter(jwtValidator, new ObjectMapper());
        request  = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    // ── BR-03 ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("BR-03: request with valid Bearer token proceeds to the filter chain")
    void test_BR03_ValidTokenAllowsRequestToProceeed() throws Exception {
        request.addHeader("Authorization", "Bearer valid.jwt.token");
        doNothing().when(jwtValidator).validate("valid.jwt.token");

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    @DisplayName("BR-03: request with no Authorization header is rejected with 401")
    void test_BR03_MissingAuthHeaderReturns401() throws Exception {
        // no Authorization header set

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getContentAsString()).contains("AUTHENTICATION_FAILURE");
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("BR-03: request with Authorization header missing Bearer prefix is rejected with 401")
    void test_BR03_NoBearerPrefixReturns401() throws Exception {
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getContentAsString()).contains("AUTHENTICATION_FAILURE");
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("BR-03: request with invalid JWT is rejected with 401 before reaching controller")
    void test_BR03_InvalidTokenReturns401BeforeReachingController() throws Exception {
        request.addHeader("Authorization", "Bearer bad.token.here");
        doThrow(new AuthenticationFailureException("AUTHENTICATION_FAILURE: invalid JWT token"))
                .when(jwtValidator).validate("bad.token.here");

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getContentAsString()).contains("AUTHENTICATION_FAILURE");
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("BR-03: 401 response body contains timestamp, status, error, and message fields")
    void test_BR03_UnauthorizedResponseBodyMatchesErrorFormat() throws Exception {
        // no Authorization header

        filter.doFilterInternal(request, response, filterChain);

        String body = response.getContentAsString();
        assertThat(body).contains("timestamp");
        assertThat(body).contains("\"status\":401");
        assertThat(body).contains("\"error\":\"Unauthorized\"");
        assertThat(body).contains("message");
    }

    @Test
    @DisplayName("BR-03: valid request does not trigger any error response")
    void test_BR03_ValidRequestProducesNoErrorResponse() throws Exception {
        request.addHeader("Authorization", "Bearer valid.jwt.token");
        doNothing().when(jwtValidator).validate(anyString());

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.getContentAsString()).isEmpty();
    }
}
