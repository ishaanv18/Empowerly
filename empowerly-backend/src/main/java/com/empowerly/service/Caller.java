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

    /** A random name each browser gives itself. Null when it is missing or not one of ours. */
    public static String device() {
        HttpServletRequest r = request();
        String id = r == null ? null : r.getHeader("X-Device");
        return id != null && id.matches("[a-f0-9]{32}") ? id : null;
    }

    /** Such as "Chrome on Windows". Order matters: most browsers also call themselves Chrome or Safari. */
    public static String browserName() {
        String agent = browser() == null ? "" : browser();
        String name = first(agent, "Edg", "Edge", "OPR/", "Opera", "SamsungBrowser", "Samsung Internet", "FxiOS", "Firefox",
                "Firefox", "Firefox", "CriOS", "Chrome", "Chrome", "Chrome", "Safari", "Safari");
        String system = first(agent, "iPhone", "iPhone", "iPad", "iPad", "Android", "Android", "Windows", "Windows",
                "Mac OS X", "Mac", "CrOS", "ChromeOS", "Linux", "Linux");
        return (name == null ? "a browser" : name) + (system == null ? "" : " on " + system);
    }

    private static String first(String text, String... signsAndNames) {
        for (int i = 0; i < signsAndNames.length; i += 2) {
            if (text.contains(signsAndNames[i])) return signsAndNames[i + 1];
        }
        return null;
    }
}
