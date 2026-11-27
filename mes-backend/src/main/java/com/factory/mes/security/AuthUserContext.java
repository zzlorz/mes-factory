package com.factory.mes.security;

import org.springframework.http.HttpStatus;

public final class AuthUserContext {
    private static final ThreadLocal<AuthPrincipal> HOLDER = new ThreadLocal<>();

    private AuthUserContext() {}

    public static void set(AuthPrincipal principal) {
        HOLDER.set(principal);
    }

    public static AuthPrincipal get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static String currentOperatorId(String fallback) {
        AuthPrincipal principal = HOLDER.get();
        if (principal == null || principal.empNo() == null) {
            return fallback;
        }
        return principal.empNo();
    }

    public static void assertLineAccess(String lineCode) {
        AuthPrincipal principal = HOLDER.get();
        if (principal != null && !principal.canAccessLine(lineCode)) {
            throw new AuthException(
                    HttpStatus.FORBIDDEN,
                    "LINE_SCOPE_FORBIDDEN",
                    "产线数据域越权：当前账号仅授权 [" + principal.lineScope() + "]，无权操作产线 [" + lineCode + "]"
            );
        }
    }
}
