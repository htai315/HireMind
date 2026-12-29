package com.hiremind.modules.auth.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Profile("!worker")
class AuthBoundary extends OncePerRequestFilter {
    private final AuthPolicy policy;
    private final Map<String,Integer> counts = new HashMap<>();
    private long window;

    AuthBoundary(AuthPolicy policy) { this.policy = policy; }

    synchronized boolean allowed(String key, int limit) {
        long minute = System.currentTimeMillis() / 60000;
        if (minute != window) {
            counts.clear();
            window = minute;
        }
        return counts.size() < 20000 && counts.merge(key, 1, Integer::sum) <= limit;
    }

    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("Referrer-Policy", "no-referrer");
        // Apply to all mutations on the API, including alternate servlet path spellings.
        if (!"GET".equals(req.getMethod()) && !"HEAD".equals(req.getMethod())) {
            if (!policy.origin.equals(req.getHeader("Origin")) || !"1".equals(req.getHeader("X-HM-Request"))) {
                reject(res, 403, "ORIGIN");
                return;
            }
            String ip = req.getHeader("X-Real-IP"); // Nginx overwrites this on the only public ingress.
            if (!allowed("ip:" + (ip == null ? req.getRemoteAddr() : ip), 120)) {
                reject(res, 429, "RATE");
                return;
            }
        }
        chain.doFilter(req,res);
    }

    private void reject(HttpServletResponse res, int status, String code) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"code\":\"" + code + "\"}");
    }
}
