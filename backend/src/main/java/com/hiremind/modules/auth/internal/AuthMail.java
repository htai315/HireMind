package com.hiremind.modules.auth.internal;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@Profile("!worker")
class AuthMail {
    private final JavaMailSender sender;
    private final AuthPolicy policy;
    private final ThreadPoolExecutor queue = new ThreadPoolExecutor(1, 2, 30, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(100));

    AuthMail(JavaMailSender sender, AuthPolicy policy) {
        this.sender = sender;
        this.policy = policy;
    }

    @PreDestroy void stop() { queue.shutdown(); }

    void deliver(String email, String purpose, String token) {
        // Called after commit. Only the mail recipient gets the plaintext token.
        queue.execute(() -> {
            try {
                String action = switch (purpose) {
                    case "SIGNUP" -> "Xác minh tài khoản";
                    case "WORK" -> "Xác minh email công việc";
                    default -> "Đặt lại mật khẩu";
                };
                var mail = new SimpleMailMessage();
                mail.setFrom("HireMind <accounts@hiremind.test>");
                mail.setTo(email);
                mail.setSubject(action + " · HireMind");
                mail.setText(action + " trong vòng 15 phút bằng liên kết dùng một lần bên dưới.\n\n"
                    + policy.origin + (purpose.equals("WORK") ? "/company/#" : "/account/#") + purpose + "=" + token
                    + "\n\nNếu bạn không yêu cầu thao tác này, hãy bỏ qua thư.");
                sender.send(mail);
            } catch (RuntimeException e) {
                LoggerFactory.getLogger(AuthMail.class).warn("auth.email.failed purpose={} type={}", purpose, e.getClass().getSimpleName());
            }
        });
    }
}
