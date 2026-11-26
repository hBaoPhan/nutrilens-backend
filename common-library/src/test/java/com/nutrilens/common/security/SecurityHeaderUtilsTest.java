package com.nutrilens.common.security;

import com.nutrilens.common.exception.ForbiddenException;
import com.nutrilens.common.exception.UnauthorizedException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SecurityHeaderUtilsTest {

    @Test
    void resolveTargetUsername_allowsSelfOrBlankForRegularUser() {
        assertEquals("baophan", SecurityHeaderUtils.resolveTargetUsername(null, "baophan", "ROLE_USER"));
        assertEquals("baophan", SecurityHeaderUtils.resolveTargetUsername("baophan", "baophan", "ROLE_USER"));
        assertEquals("baophan", SecurityHeaderUtils.resolveTargetUsername("BAOPHAN", "baophan", "ROLE_USER"));
    }

    @Test
    void resolveTargetUsername_blocksOtherUserForRegularUser() {
        assertThrows(ForbiddenException.class,
                () -> SecurityHeaderUtils.resolveTargetUsername("admin", "baophan", "ROLE_USER"));
    }

    @Test
    void resolveTargetUsername_allowsAnyUserForAdmin() {
        assertEquals("baophan", SecurityHeaderUtils.resolveTargetUsername("baophan", "admin", "ROLE_ADMIN"));
    }

    @Test
    void resolveTargetUsername_rejectsMissingGatewayUsername() {
        assertThrows(UnauthorizedException.class,
                () -> SecurityHeaderUtils.resolveTargetUsername("baophan", "", "ROLE_USER"));
    }

    @Test
    void assertOwnerOrAdmin_enforcesOwnership() {
        assertDoesNotThrow(() -> SecurityHeaderUtils.assertOwnerOrAdmin("baophan", "baophan", "ROLE_USER"));
        assertDoesNotThrow(() -> SecurityHeaderUtils.assertOwnerOrAdmin("baophan", "admin", "ROLE_ADMIN"));
        assertThrows(ForbiddenException.class,
                () -> SecurityHeaderUtils.assertOwnerOrAdmin("admin", "baophan", "ROLE_USER"));
    }

    @Test
    void assertInternalToken_matchesConstantTime() {
        assertDoesNotThrow(() -> SecurityHeaderUtils.assertInternalToken("super-secret-internal", "super-secret-internal"));
        assertThrows(ForbiddenException.class,
                () -> SecurityHeaderUtils.assertInternalToken("wrong-secret", "super-secret-internal"));
        assertThrows(ForbiddenException.class,
                () -> SecurityHeaderUtils.assertInternalToken(null, "super-secret-internal"));
    }
}
