package com.empowerly.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Who is behind the request being handled now. Everything is null in jobs that run by themselves. */
public final class Caller {

    private Caller() {
    }

    private static HttpServletRequest request() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null;
    }

    private static String clean(String s, int max) {
        return s == null || s.isBlank() ? null : s.trim().substring(0, Math.min(max, s.trim().length()));
    }

    public static String userId() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null || !a.isAuthenticated() || a instanceof AnonymousAuthenticationToken ? null : a.getName();
    }

    /** The address to show. Behind a proxy that only sends X-Forwarded-For, the sender can fake it. */
    public static String address() {
        HttpServletRequest r = request();
        if (r == null) return null;
        String forwarded = r.getHeader("X-Forwarded-For");
        if (r.getHeader("CF-Connecting-IP") == null && forwarded != null && !forwarded.isBlank()) {
            return clean(forwarded.split(",", 2)[0], 64);
        }
        return limitAddress();
    }

    /** The address to limit tries by. It never uses X-Forwarded-For, or changing that would reset the limit. */
    public static String limitAddress() {
        HttpServletRequest r = request();
        if (r == null) return null;
        String edge = clean(r.getHeader("CF-Connecting-IP"), 64);
        return edge != null ? edge : r.getRemoteAddr();
    }

    /** Wrong passwords are counted per email and address, so a stranger can't lock somebody else out. */
    public static String passwordKey(String email) {
        return email.trim().toLowerCase() + "|" + limitAddress();
    }

    public static String browser() {
        HttpServletRequest r = request();
        return r == null ? null : clean(r.getHeader("User-Agent"), 300);
    }
}
