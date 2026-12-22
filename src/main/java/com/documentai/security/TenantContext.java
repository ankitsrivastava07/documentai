package com.documentai.security;

import java.util.Set;

public final class TenantContext {

    public record RequestContext(
            String userId,
            String username,
            Set<String> roles
    ) {}

    private static final ThreadLocal<RequestContext> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(RequestContext context) {
        CURRENT.set(context);
    }

    public static RequestContext get() {
        return CURRENT.get();
    }

    /*public static String getTenantId() {
        RequestContext ctx = CURRENT.get();
        return ctx != null ? ctx.tenantId() : null;
    }*/

    public static String getUserId() {
        RequestContext ctx = CURRENT.get();
        return ctx != null ? ctx.userId() : null;
    }

    public static void clear() {
        CURRENT.remove();
    }
}