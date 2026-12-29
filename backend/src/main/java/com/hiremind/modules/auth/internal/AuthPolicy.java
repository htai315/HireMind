package com.hiremind.modules.auth.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.ResponseCookie;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class AuthPolicy {
    static final String SESSION = "HM_SESSION";
    static final Duration SESSION_LIFE = Duration.ofHours(12);
    static final Set<String> PUBLIC_ROLES = Set.of("CANDIDATE", "RECRUITER");
    private static final Pattern MAIL = Pattern.compile("[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9-]+(?:[.][a-z0-9-]+)+");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();
    final String origin;

    AuthPolicy(@Value("${HM_ORIGIN:http://127.0.0.1:8080}") String origin) {
        this.origin = origin;
        if (!origin.matches("https://[A-Za-z0-9.-]+(:[0-9]+)?|http://(localhost|127[.]0[.]0[.]1)(:[0-9]+)?")) {
            throw new IllegalStateException("Set HM_ORIGIN to a public HTTPS origin or local development origin");
        }
    }

    String cookie(String name, String value, Duration lifetime) {
        return ResponseCookie.from(name, value).httpOnly(true).secure(origin.startsWith("https://"))
            .sameSite("Lax").path("/").maxAge(lifetime).build().toString();
    }

    static String token() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return URL.encodeToString(bytes);
    }

    static String hash(String value) {
        try {
            return URL.encodeToString(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String email(String value) {
        String normalized = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !MAIL.matcher(normalized).matches()
                || normalized.startsWith(".") || normalized.contains("..") || normalized.contains(".@"))
            throw new Failure(422, "EMAIL", "Hãy nhập địa chỉ email hợp lệ.");
        return normalized;
    }

    static String publicRole(String role) {
        if (role == null || !PUBLIC_ROLES.contains(role))
            throw new Failure(403, "ROLE", "Không thể chọn vai trò này.");
        return role;
    }

    static Failure expired() {
        return new Failure(401, "SESSION", "Phiên không còn hiệu lực. Vui lòng đăng nhập lại.");
    }

    static Failure invalidToken() {
        return new Failure(422, "TOKEN", "Liên kết không hợp lệ hoặc đã hết hạn. Hãy yêu cầu liên kết mới.");
    }

    static class Failure extends RuntimeException {
        final int status;
        final String code;
        Failure(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }
}
