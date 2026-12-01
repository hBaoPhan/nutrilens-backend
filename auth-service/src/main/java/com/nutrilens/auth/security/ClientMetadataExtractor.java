package com.nutrilens.auth.security;

import com.nutrilens.auth.dto.ClientRequestMetadata;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Extracts and sanitizes real client IP, device name, platform, and User-Agent
 * from reverse-proxy headers (X-Forwarded-For / X-Real-IP) and client headers (X-Device-Name / X-Device-Platform).
 */
public final class ClientMetadataExtractor {

    public static final String HEADER_DEVICE_NAME = "X-Device-Name";
    public static final String HEADER_DEVICE_PLATFORM = "X-Device-Platform";

    private ClientMetadataExtractor() {
    }

    public static ClientRequestMetadata extract(HttpServletRequest request) {
        if (request == null) {
            return ClientRequestMetadata.unknown();
        }
        String ip = extractClientIp(request);
        String userAgent = sanitize(request.getHeader("User-Agent"), 500);
        String explicitDevice = sanitize(request.getHeader(HEADER_DEVICE_NAME), 150);
        String explicitPlatform = sanitize(request.getHeader(HEADER_DEVICE_PLATFORM), 30).toUpperCase();

        String platform = !explicitPlatform.isEmpty() ? explicitPlatform : detectPlatform(userAgent);
        String deviceName = !explicitDevice.isEmpty() ? explicitDevice : detectDeviceName(userAgent);

        return ClientRequestMetadata.builder()
                .ipAddress(ip)
                .deviceName(deviceName)
                .platform(platform)
                .userAgent(userAgent)
                .build();
    }

    private static String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            if (!first.isEmpty()) {
                return sanitize(first, 45);
            }
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return sanitize(xRealIp, 45);
        }
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? sanitize(remoteAddr, 45) : "unknown";
    }

    static String detectPlatform(String ua) {
        if (ua == null || ua.isBlank()) {
            return "UNKNOWN";
        }
        String lower = ua.toLowerCase();
        if (lower.contains("unityplayer")) {
            if (lower.contains("android")) return "ANDROID";
            if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("ios")) return "IOS";
            return "UNITY";
        }
        if (lower.contains("android")) return "ANDROID";
        if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("ios")) return "IOS";
        if (lower.contains("mozilla/") || lower.contains("chrome/") || lower.contains("safari/") || lower.contains("firefox/") || lower.contains("edg/")) {
            return "WEB";
        }
        if (lower.contains("curl") || lower.contains("postman") || lower.contains("powershell") || lower.contains("python")) {
            return "API_CLIENT";
        }
        return "OTHER";
    }

    static String detectDeviceName(String ua) {
        if (ua == null || ua.isBlank()) {
            return "Unknown Device";
        }
        String lower = ua.toLowerCase();
        String browser;
        if (lower.contains("unityplayer")) browser = "Unity AR App";
        else if (lower.contains("edg/")) browser = "Edge";
        else if (lower.contains("chrome/") && !lower.contains("chromium")) browser = "Chrome";
        else if (lower.contains("firefox/")) browser = "Firefox";
        else if (lower.contains("safari/") && !lower.contains("chrome/")) browser = "Safari";
        else if (lower.contains("postman")) browser = "Postman";
        else if (lower.contains("curl")) browser = "curl";
        else if (lower.contains("powershell")) browser = "PowerShell";
        else browser = "Client";

        String os;
        if (lower.contains("windows nt 10")) os = "Windows 10/11";
        else if (lower.contains("windows")) os = "Windows";
        else if (lower.contains("android")) os = "Android";
        else if (lower.contains("iphone")) os = "iPhone (iOS)";
        else if (lower.contains("ipad")) os = "iPad (iPadOS)";
        else if (lower.contains("mac os x")) os = "macOS";
        else if (lower.contains("linux")) os = "Linux";
        else os = "Unknown OS";

        return sanitize(browser + " on " + os, 150);
    }

    private static String sanitize(String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        // Strip CR/LF/control chars to prevent log injection & XSS payloads
        String cleaned = raw.replaceAll("[\\r\\n\\t\\p{Cntrl}]+", " ").trim();
        return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
    }
}
