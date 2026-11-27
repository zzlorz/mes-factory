package com.factory.mes.security;

import java.util.Arrays;
import java.util.Set;

public record AuthPrincipal(
        Long userId,
        String empNo,
        String displayName,
        Set<String> roles,
        Set<String> permissions,
        String lineScope,
        String authChannel
) {
    public boolean isAdmin() {
        return roles != null && roles.contains("ADMIN");
    }

    public boolean hasPermission(String permission) {
        if (isAdmin()) {
            return true;
        }
        return permissions != null && permissions.contains(permission);
    }

    public boolean hasAnyPermission(String... required) {
        if (required == null || required.length == 0 || isAdmin()) {
            return true;
        }
        for (String perm : required) {
            if (hasPermission(perm)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAccessLine(String lineCode) {
        if (isAdmin() || lineScope == null || lineScope.isBlank() || "ALL".equalsIgnoreCase(lineScope.trim())) {
            return true;
        }
        if (lineCode == null || lineCode.isBlank()) {
            return true;
        }
        return Arrays.stream(lineScope.split(","))
                .map(String::trim)
                .anyMatch(s -> s.equalsIgnoreCase(lineCode.trim()));
    }

    public String rolesCsv() {
        if (roles == null || roles.isEmpty()) {
            return "";
        }
        return String.join(",", roles);
    }
}
