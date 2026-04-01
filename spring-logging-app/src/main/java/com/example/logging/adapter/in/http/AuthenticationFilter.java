package com.example.logging.adapter.in.http;

import com.example.logging.domain.auth.JwtValidator;
import com.example.logging.exception.AuthenticationFailureException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP inbound adapter (BR-03):
 * Intercepts every request, extracts the Bearer token, and delegates
 * validation to JwtValidator before the request reaches any controller.
 *
 * Responds with HTTP 401 and a JSON body matching the project error format
 * if no token is present or the token fails validation.
 */
@Component
public class AuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtValidator jwtValidator;
    private final ObjectMapper objectMapper;

    public AuthenticationFilter(JwtValidator jwtValidator, ObjectMapper objectMapper) {
        this.jwtValidator = jwtValidator;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(AUTHORIZATION_HEADER);

        // BR-03: reject immediately if the Authorization header is absent or malformed
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            sendUnauthorized(response, "AUTHENTICATION_FAILURE: no JWT token provided");
            return;
        }

        String token = header.substring(BEARER_PREFIX.length()).strip();

        try {
            jwtValidator.validate(token);
        } catch (AuthenticationFailureException ex) {
            sendUnauthorized(response, ex.getMessage());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void sendUnauthorized(HttpServletResponse response, String message) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", HttpStatus.UNAUTHORIZED.value());
        body.put("error", HttpStatus.UNAUTHORIZED.getReasonPhrase());
        body.put("message", message);

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), body);
    }
}
