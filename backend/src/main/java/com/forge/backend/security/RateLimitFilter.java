package com.forge.backend.security;

import com.forge.backend.security.TokenBucketRateLimiter.RateLimitDecision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class RateLimitFilter extends OncePerRequestFilter {

    private final TokenBucketRateLimiter rateLimiter;
    private final SecurityAuditClient securityAuditClient;

    public RateLimitFilter(TokenBucketRateLimiter rateLimiter, SecurityAuditClient securityAuditClient) {
        this.rateLimiter = rateLimiter;
        this.securityAuditClient = securityAuditClient;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        RateLimitDecision decision = rateLimiter.tryConsume(clientKey(request));
        response.setHeader("X-RateLimit-Limit", Integer.toString(decision.limit()));
        response.setHeader("X-RateLimit-Remaining", Long.toString(decision.remaining()));
        if (!decision.allowed()) {
            rateLimiter.recordRejection();
            securityAuditClient.publish(new SecurityAuditEvent(
                    "RATE_LIMIT_REJECTED",
                    clientKey(request),
                    request.getRemoteAddr(),
                    request.getRequestURI(),
                    java.util.Map.of("method", request.getMethod())));
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", Long.toString(decision.retryAfterSeconds()));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"Too Many Requests\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String clientKey(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof UserPrincipal principal) {
            return "user:" + principal.getUserId();
        }
        return "ip:" + request.getRemoteAddr();
    }
}
