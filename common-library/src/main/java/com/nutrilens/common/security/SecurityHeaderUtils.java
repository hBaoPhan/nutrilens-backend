package com.nutrilens.common.security;

import com.nutrilens.common.exception.ForbiddenException;
import com.nutrilens.common.exception.UnauthorizedException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class SecurityHeaderUtils {

    public static final String HEADER_USER_USERNAME = "X-User-Username";
    public static final String HEADER_USER_ROLE = "X-User-Role";
    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-ID";
    public static final String MDC_CORRELATION_ID = "correlationId";

    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_NUTRITIONIST = "ROLE_NUTRITIONIST";
    public static final String ROLE_USER = "ROLE_USER";

    private SecurityHeaderUtils() {
    }

    public static boolean isAdmin(String role) {
        return role != null && ROLE_ADMIN.equalsIgnoreCase(role.trim());
    }

    public static boolean hasAnyRole(String role, String... allowedRoles) {
        if (role == null || role.isBlank() || allowedRoles == null) {
            return false;
        }
        String normalized = role.trim();
        for (String allowed : allowedRoles) {
            if (allowed != null && allowed.equalsIgnoreCase(normalized)) {
                return true;
            }
        }
        return false;
    }

    public static String requireAuthenticatedUsername(String gatewayUsername) {
        if (gatewayUsername == null || gatewayUsername.isBlank()) {
            throw new UnauthorizedException("Unauthorized: Missing authenticated user context");
        }
        return gatewayUsername.trim();
    }

    public static Long parseOptionalUserId(String gatewayUserId) {
        if (gatewayUserId == null || gatewayUserId.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(gatewayUserId.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static void requireRole(String role, String... allowedRoles) {
        if (!hasAnyRole(role, allowedRoles)) {
            throw new ForbiddenException("Forbidden: Insufficient privileges for this operation");
        }
    }

    /**
     * Resolves target username while enforcing strict Anti-IDOR.
     * Regular users can only target themselves; admins may target any user.
     */
    public static String resolveTargetUsername(String requestedUsername, String gatewayUsername, String role) {
        String authenticated = requireAuthenticatedUsername(gatewayUsername);
        if (requestedUsername == null || requestedUsername.isBlank()) {
            return authenticated;
        }
        String requested = requestedUsername.trim();
        if (requested.equalsIgnoreCase(authenticated)) {
            return authenticated;
        }
        if (isAdmin(role)) {
            return requested;
        }
        throw new ForbiddenException("Forbidden: You are not allowed to access or modify another user's resources");
    }

    public static void assertOwnerOrAdmin(String resourceOwnerUsername, String gatewayUsername, String role) {
        String authenticated = requireAuthenticatedUsername(gatewayUsername);
        if (isAdmin(role)) {
            return;
        }
        if (resourceOwnerUsername == null || !resourceOwnerUsername.trim().equalsIgnoreCase(authenticated)) {
            throw new ForbiddenException("Forbidden: You do not own this resource");
        }
    }

    public static void assertInternalToken(String providedToken, String expectedToken) {
        if (providedToken == null || providedToken.isBlank() || expectedToken == null || expectedToken.isBlank()) {
            throw new ForbiddenException("Forbidden: Missing internal service credentials");
        }
        boolean matched = MessageDigest.isEqual(
                providedToken.trim().getBytes(StandardCharsets.UTF_8),
                expectedToken.trim().getBytes(StandardCharsets.UTF_8)
        );
        if (!matched) {
            throw new ForbiddenException("Forbidden: Invalid internal service credentials");
        }
    }
}
