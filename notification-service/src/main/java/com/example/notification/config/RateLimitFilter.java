package com.example.notification.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final int limit;
    private final long windowMillis;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(
            ObjectMapper objectMapper,
            @Value("${app.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.rate-limit.limit:100}") int limit,
            @Value("${app.rate-limit.window-seconds:60}") long windowSeconds) {
        if (limit < 1) {
            throw new IllegalArgumentException("app.rate-limit.limit must be greater than zero");
        }
        if (windowSeconds < 1) {
            throw new IllegalArgumentException("app.rate-limit.window-seconds must be greater than zero");
        }
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.limit = limit;
        this.windowMillis = windowSeconds * 1000;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!enabled) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientId = clientId(request);
        long now = System.currentTimeMillis();
        Window window = windows.compute(clientId, (key, current) ->
                current == null || now >= current.resetAtMillis()
                        ? new Window(now + windowMillis)
                        : current);

        int remaining;
        boolean allowed;
        synchronized (window) {
            if (now >= window.resetAtMillis()) {
                window.reset(now + windowMillis);
            }
            allowed = window.count() < limit;
            if (allowed) {
                window.increment();
            }
            remaining = Math.max(0, limit - window.count());
        }

        long resetEpochSeconds = (window.resetAtMillis() + 999) / 1000;
        long retryAfterSeconds = Math.max(1, (window.resetAtMillis() - now + 999) / 1000);
        response.setHeader("X-RateLimit-Limit", Integer.toString(limit));
        response.setHeader("X-RateLimit-Remaining", Integer.toString(remaining));
        response.setHeader("X-RateLimit-Reset", Long.toString(resetEpochSeconds));

        if (!allowed) {
            response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded");
            problem.setProperty("retryAfterSeconds", retryAfterSeconds);
            objectMapper.writeValue(response.getOutputStream(), problem);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String clientId(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",", 2)[0].trim();
        }
        return request.getRemoteAddr();
    }

    private static final class Window {
        private int count;
        private long resetAtMillis;

        Window(long resetAtMillis) {
            this.resetAtMillis = resetAtMillis;
        }

        int count() {
            return count;
        }

        long resetAtMillis() {
            return resetAtMillis;
        }

        void increment() {
            count++;
        }

        void reset(long newResetAtMillis) {
            count = 0;
            resetAtMillis = newResetAtMillis;
        }
    }
}
