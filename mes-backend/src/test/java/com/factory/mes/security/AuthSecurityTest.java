package com.factory.mes.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AuthSecurityTest {

    @Test
    void passwordUtil_hashesAndVerifies() {
        String hashed = PasswordUtil.hash("123456");
        assertTrue(hashed.contains(":"));
        assertTrue(PasswordUtil.verify("123456", hashed));
        assertFalse(PasswordUtil.verify("wrong", hashed));
    }

    @Test
    void jwtUtil_createsAndValidatesToken() {
        JwtUtil jwt = new JwtUtil(new ObjectMapper(), "TestSecretKey1234567890", 3600);
        String token = jwt.createToken("qe01", "BADGE_SWIPE");
        Map<String, Object> claims = jwt.parseAndValidate(token);
        assertNotNull(claims);
        assertEquals("qe01", claims.get("sub"));
        assertEquals("BADGE_SWIPE", claims.get("ch"));

        assertNull(jwt.parseAndValidate(token + "tamper"));
    }

    @Test
    void authPrincipal_enforcesPermissionsAndLineScope() {
        AuthPrincipal operator = new AuthPrincipal(
                5L, "op01", "陈师傅",
                Set.of("OPERATOR"),
                Set.of("view:twin", "action:wip:pass"),
                "LINE-SLV-03",
                "BADGE_SWIPE"
        );
        assertTrue(operator.hasPermission("action:wip:pass"));
        assertFalse(operator.hasPermission("action:wip:rework"));
        assertTrue(operator.canAccessLine("LINE-SLV-03"));
        assertFalse(operator.canAccessLine("LINE-SMT-01"));

        AuthPrincipal admin = new AuthPrincipal(
                1L, "admin", "管理员",
                Set.of("ADMIN"), Set.of(), "ALL", "USER_JWT"
        );
        assertTrue(admin.hasPermission("action:wip:rework"));
        assertTrue(admin.canAccessLine("LINE-SMT-01"));
    }
}
