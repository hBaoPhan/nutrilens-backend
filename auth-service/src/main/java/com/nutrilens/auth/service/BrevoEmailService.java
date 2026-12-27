package com.nutrilens.auth.service;

import com.nutrilens.common.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Sends transactional OTP verification emails via Brevo REST API v3 using Spring RestClient.
 * Never logs API keys or plaintext OTP codes.
 */
@Service
@Slf4j
public class BrevoEmailService {

    private final RestClient restClient;
    private final String apiKey;
    private final String senderEmail;
    private final String senderName;
    private final String apiUrl;

    public BrevoEmailService(
            @Value("${nutrilens.brevo.api-key:}") String apiKey,
            @Value("${nutrilens.brevo.sender-email:}") String senderEmail,
            @Value("${nutrilens.brevo.sender-name:AR-NutriLens}") String senderName,
            @Value("${nutrilens.brevo.api-url:https://api.brevo.com/v3/smtp/email}") String apiUrl) {
        this.restClient = RestClient.builder().build();
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.senderEmail = senderEmail != null ? senderEmail.trim() : "";
        this.senderName = (senderName != null && !senderName.isBlank()) ? senderName.trim() : "AR-NutriLens";
        this.apiUrl = (apiUrl != null && !apiUrl.isBlank()) ? apiUrl.trim() : "https://api.brevo.com/v3/smtp/email";
    }

    public boolean isConfigured() {
        return !apiKey.isBlank() && !senderEmail.isBlank();
    }

    public void sendRegistrationOtpEmail(String toEmail, String fullName, String otpCode, int expiryMinutes) {
        if (!isConfigured()) {
            log.error("[BREVO] Email service is not configured (missing BREVO_API_KEY or BREVO_SENDER_EMAIL)");
            throw new BadRequestException("Dịch vụ gửi email OTP (Brevo) chưa được cấu hình trên máy chủ");
        }

        String safeName = escapeHtml((fullName != null && !fullName.isBlank()) ? fullName.trim() : "bạn");
        String safeOtp = escapeHtml(otpCode);

        String htmlContent = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 520px; margin: 0 auto; padding: 24px; background: #f8fafc; border-radius: 16px;">
                  <div style="background: #ffffff; border-radius: 14px; padding: 28px; border: 1px solid #e2e8f0;">
                    <h2 style="margin: 0 0 8px 0; color: #0f766e; font-size: 20px;">AR-NutriLens</h2>
                    <p style="margin: 0 0 18px 0; color: #475569; font-size: 14px;">Xin chào <strong>%s</strong>,</p>
                    <p style="margin: 0 0 16px 0; color: #334155; font-size: 14px; line-height: 1.6;">
                      Cảm ơn bạn đã đăng ký tài khoản <strong>AR-NutriLens</strong>. Vui lòng nhập mã xác thực OTP gồm 6 chữ số dưới đây để hoàn tất đăng ký:
                    </p>
                    <div style="text-align: center; margin: 22px 0; padding: 16px; background: #f0fdfa; border: 1px dashed #14b8a6; border-radius: 12px;">
                      <span style="font-size: 32px; font-weight: 800; letter-spacing: 8px; color: #0f766e;">%s</span>
                    </div>
                    <p style="margin: 0 0 10px 0; color: #64748b; font-size: 13px;">
                      Mã OTP có hiệu lực trong <strong>%d phút</strong> và chỉ sử dụng được một lần.
                    </p>
                    <p style="margin: 0; color: #94a3b8; font-size: 12px;">
                      Nếu bạn không yêu cầu đăng ký tài khoản, vui lòng bỏ qua email này và không chia sẻ mã cho bất kỳ ai.
                    </p>
                  </div>
                </div>
                """.formatted(safeName, safeOtp, Math.max(1, expiryMinutes));

        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", senderName, "email", senderEmail),
                "to", List.of(Map.of("email", toEmail, "name", (fullName != null && !fullName.isBlank()) ? fullName.trim() : toEmail)),
                "subject", "[AR-NutriLens] Mã xác thực đăng ký tài khoản (OTP)",
                "htmlContent", htmlContent
        );

        try {
            restClient.post()
                    .uri(apiUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("accept", MediaType.APPLICATION_JSON_VALUE)
                    .header("api-key", apiKey)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            log.info("[BREVO] Dispatched registration OTP email to {}", maskEmail(toEmail));
        } catch (Exception ex) {
            log.error("[BREVO] Failed to send OTP email to {}: {}", maskEmail(toEmail), ex.getMessage());
            throw new BadRequestException("Không thể gửi email xác thực OTP qua Brevo. Vui lòng thử lại sau.");
        }
    }

    private static String escapeHtml(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        String[] parts = email.split("@", 2);
        String local = parts[0];
        String prefix = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return prefix + "***@" + parts[1];
    }
}
