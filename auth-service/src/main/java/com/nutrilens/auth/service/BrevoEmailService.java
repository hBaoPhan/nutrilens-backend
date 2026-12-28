package com.nutrilens.auth.service;

import com.nutrilens.common.event.EmailNotificationEvent;
import com.nutrilens.common.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Sends transactional emails (OTP verification, security alerts, and weekly nutrition digests)
 * via Brevo REST API v3 using Spring RestClient.
 * Security: never logs API keys or plaintext OTP codes; HTML-escapes every dynamic field.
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

        dispatchHtmlEmail(toEmail, fullName, "[AR-NutriLens] Mã xác thực đăng ký tài khoản (OTP)", htmlContent, "OTP");
    }

    public void sendSecurityAlertEmail(
            String toEmail,
            String fullName,
            String alertType,
            Map<String, String> data) {
        Map<String, String> safeData = data != null ? data : Collections.emptyMap();
        String safeName = escapeHtml((fullName != null && !fullName.isBlank()) ? fullName.trim() : "bạn");
        String device = escapeHtml(safeData.getOrDefault("deviceName", "Thiết bị không xác định"));
        String platform = escapeHtml(safeData.getOrDefault("platform", "UNKNOWN"));
        String ipAddress = escapeHtml(safeData.getOrDefault("ipAddress", "unknown"));
        String timeStr = escapeHtml(safeData.getOrDefault("occurredAt", ""));

        String subject;
        String headline;
        String accentColor;
        String detailParagraph;

        if (EmailNotificationEvent.TYPE_PASSWORD_CHANGED.equals(alertType)) {
            subject = "[AR-NutriLens] Mật khẩu tài khoản của bạn vừa được thay đổi";
            headline = "Xác nhận đổi mật khẩu thành công";
            accentColor = "#0f766e";
            detailParagraph = "Mật khẩu tài khoản AR-NutriLens của bạn vừa được thay đổi và toàn bộ phiên đăng nhập cũ trên các thiết bị khác đã được thu hồi tự động.";
        } else if (EmailNotificationEvent.TYPE_SESSION_REPLAY_ALERT.equals(alertType)) {
            subject = "[AR-NutriLens] Cảnh báo bảo mật khẩn cấp: Phiên đăng nhập bất thường";
            headline = "Phát hiện truy cập tái sử dụng phiên cũ";
            accentColor = "#b91c1c";
            detailParagraph = "Hệ thống phát hiện một Refresh Token đã thu hồi bị sử dụng lại. Để bảo vệ tài khoản, toàn bộ phiên đăng nhập hiện hành đã bị đăng xuất bắt buộc. Vui lòng đổi mật khẩu ngay.";
        } else {
            subject = "[AR-NutriLens] Cảnh báo đăng nhập từ thiết bị mới";
            headline = "Đăng nhập mới vào tài khoản của bạn";
            accentColor = "#b45309";
            detailParagraph = "Tài khoản AR-NutriLens của bạn vừa đăng nhập thành công từ một thiết bị hoặc nền tảng chưa từng ghi nhận trước đây.";
        }

        String htmlContent = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 540px; margin: 0 auto; padding: 24px; background: #f8fafc; border-radius: 16px;">
                  <div style="background: #ffffff; border-radius: 14px; padding: 28px; border: 1px solid #e2e8f0;">
                    <h2 style="margin: 0 0 8px 0; color: %s; font-size: 20px;">%s</h2>
                    <p style="margin: 0 0 16px 0; color: #475569; font-size: 14px;">Xin chào <strong>%s</strong>,</p>
                    <p style="margin: 0 0 18px 0; color: #334155; font-size: 14px; line-height: 1.6;">%s</p>
                    <div style="background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 10px; padding: 14px 16px; margin-bottom: 18px; font-size: 13px; color: #334155;">
                      <p style="margin: 4px 0;"><strong>Thiết bị:</strong> %s (%s)</p>
                      <p style="margin: 4px 0;"><strong>Địa chỉ IP:</strong> %s</p>
                      <p style="margin: 4px 0;"><strong>Thời điểm:</strong> %s</p>
                    </div>
                    <p style="margin: 0; color: #64748b; font-size: 12px;">
                      Nếu đây không phải là bạn, hãy mở ứng dụng AR-NutriLens và đổi mật khẩu ngay lập tức.
                    </p>
                  </div>
                </div>
                """.formatted(accentColor, escapeHtml(headline), safeName, escapeHtml(detailParagraph), device, platform, ipAddress, timeStr);

        dispatchHtmlEmail(toEmail, fullName, subject, htmlContent, alertType);
    }

    public void sendWeeklyNutritionDigestEmail(
            String toEmail,
            String fullName,
            Map<String, String> data) {
        Map<String, String> safeData = data != null ? data : Collections.emptyMap();
        String safeName = escapeHtml((fullName != null && !fullName.isBlank()) ? fullName.trim() : "bạn");
        String weekRange = escapeHtml(safeData.getOrDefault("weekRange", "7 ngày qua"));
        String mealCount = escapeHtml(safeData.getOrDefault("mealCount", "0"));
        String avgDailyKcal = escapeHtml(safeData.getOrDefault("avgDailyKcal", "0"));
        String dailyGoalKcal = escapeHtml(safeData.getOrDefault("dailyGoalKcal", "2000"));
        String avgProteinG = escapeHtml(safeData.getOrDefault("avgProteinG", "0"));
        String waterGoalDays = escapeHtml(safeData.getOrDefault("waterGoalDays", "0"));
        String streakDays = escapeHtml(safeData.getOrDefault("streakDays", "0"));

        String htmlContent = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 560px; margin: 0 auto; padding: 24px; background: #f8fafc; border-radius: 16px;">
                  <div style="background: #ffffff; border-radius: 14px; padding: 28px; border: 1px solid #e2e8f0;">
                    <h2 style="margin: 0 0 6px 0; color: #0f766e; font-size: 20px;">AR-NutriLens — Tổng kết Dinh dưỡng Tuần</h2>
                    <p style="margin: 0 0 18px 0; color: #64748b; font-size: 13px;">Giai đoạn: %s</p>
                    <p style="margin: 0 0 16px 0; color: #334155; font-size: 14px;">Xin chào <strong>%s</strong>, dưới đây là tóm tắt thói quen dinh dưỡng của bạn trong tuần qua:</p>
                    <table style="width: 100%%; border-collapse: collapse; margin: 16px 0; font-size: 14px;">
                      <tr>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; color: #475569;">Tổng số bữa đã ghi nhận</td>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; text-align: right; font-weight: 700; color: #0f172a;">%s bữa</td>
                      </tr>
                      <tr>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; color: #475569;">Calo trung bình / ngày</td>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; text-align: right; font-weight: 700; color: #0f766e;">%s / %s kcal</td>
                      </tr>
                      <tr>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; color: #475569;">Protein trung bình / ngày</td>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; text-align: right; font-weight: 700; color: #0f172a;">%s g</td>
                      </tr>
                      <tr>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; color: #475569;">Số ngày đạt mục tiêu nước</td>
                        <td style="padding: 10px 12px; border-bottom: 1px solid #e2e8f0; text-align: right; font-weight: 700; color: #0284c7;">%s / 7 ngày</td>
                      </tr>
                      <tr>
                        <td style="padding: 10px 12px; color: #475569;">Chuỗi hoạt động (Streak)</td>
                        <td style="padding: 10px 12px; text-align: right; font-weight: 700; color: #ea580c;">%s ngày</td>
                      </tr>
                    </table>
                    <p style="margin: 16px 0 0 0; color: #64748b; font-size: 12px;">
                      Tiếp tục duy trì thói quen quét bữa ăn đều đặn cùng AR-NutriLens để tối ưu mục tiêu sức khỏe của bạn!
                    </p>
                  </div>
                </div>
                """.formatted(weekRange, safeName, mealCount, avgDailyKcal, dailyGoalKcal, avgProteinG, waterGoalDays, streakDays);

        dispatchHtmlEmail(toEmail, fullName, "[AR-NutriLens] Báo cáo tổng kết dinh dưỡng tuần (" + weekRange + ")", htmlContent, "WEEKLY_DIGEST");
    }

    private void dispatchHtmlEmail(String toEmail, String fullName, String subject, String htmlContent, String tag) {
        if (!isConfigured()) {
            log.error("[BREVO] Email service is not configured (missing BREVO_API_KEY or BREVO_SENDER_EMAIL)");
            throw new BadRequestException("Dịch vụ gửi email OTP (Brevo) chưa được cấu hình trên máy chủ");
        }
        if (toEmail == null || toEmail.isBlank()) {
            throw new IllegalArgumentException("Recipient email cannot be blank");
        }

        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", senderName, "email", senderEmail),
                "to", List.of(Map.of("email", toEmail.trim(), "name",
                        (fullName != null && !fullName.isBlank()) ? fullName.trim() : toEmail.trim())),
                "subject", subject,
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
            log.info("[BREVO] Dispatched {} email to {}", tag, maskEmail(toEmail));
        } catch (Exception ex) {
            log.error("[BREVO] Failed to send {} email to {}: {}", tag, maskEmail(toEmail), ex.getMessage());
            throw new IllegalStateException("Không thể gửi email qua Brevo (" + tag + "): " + ex.getMessage(), ex);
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
