package dev.sabih.ledgerlite.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Answers only requests addressed to, and coming from, {@code ledgerlite.allowed-hosts}. */
@Component
public class LocalRequestFilter extends OncePerRequestFilter {
    private final Set<String> names;

    public LocalRequestFilter(@Value("${ledgerlite.allowed-hosts}") Set<String> names) {
        this.names = names;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (LocalRequests.allowed(request.getHeader("Host"), request.getHeader("Origin"), names)) {
            chain.doFilter(request, response);
        } else {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "host or origin not allowed");
        }
    }
}
