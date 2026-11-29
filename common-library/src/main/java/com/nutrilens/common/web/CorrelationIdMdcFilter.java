package com.nutrilens.common.web;

import com.nutrilens.common.security.SecurityHeaderUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Populates SLF4J MDC with X-Correlation-ID for end-to-end log tracing across Spring MVC microservices.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdMdcFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String incoming = request.getHeader(SecurityHeaderUtils.HEADER_CORRELATION_ID);
        String correlationId = (incoming != null && !incoming.isBlank())
                ? incoming.trim().substring(0, Math.min(incoming.trim().length(), 64))
                : UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        MDC.put(SecurityHeaderUtils.MDC_CORRELATION_ID, correlationId);
        response.setHeader(SecurityHeaderUtils.HEADER_CORRELATION_ID, correlationId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(SecurityHeaderUtils.MDC_CORRELATION_ID);
        }
    }
}
