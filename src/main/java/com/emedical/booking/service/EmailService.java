package com.emedical.booking.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.service.notification.OtpNotificationSender;

import jakarta.annotation.PostConstruct;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class EmailService implements OtpNotificationSender {

    private static final String DEFAULT_FROM_NAME = "Phòng khám Đa khoa An Tâm";
    private static final Set<String> PLACEHOLDER_VALUES = Set.of(
            "your_email@gmail.com",
            "your-email@gmail.com",
            "example@gmail.com",
            "your_brevo_api_key",
            "your-brevo-api-key",
            "your_gmail_app_password",
            "your_app_password",
            "changeme",
            "change_me");

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final JavaMailSender directMailSender;
    private final Environment environment;

    @Value("${spring.mail.host:${MAIL_HOST:}}")
    private String mailHost;

    @Value("${spring.mail.port:${MAIL_PORT:587}}")
    private int mailPort = 587;

    @Value("${spring.mail.username:${MAIL_USERNAME:}}")
    private String mailUsername;

    @Value("${spring.mail.password:${MAIL_PASSWORD:}}")
    private String mailPassword;

    @Value("${spring.mail.properties.mail.smtp.auth:${MAIL_SMTP_AUTH:true}}")
    private boolean smtpAuth = true;

    @Value("${spring.mail.properties.mail.smtp.starttls.enable:${MAIL_SMTP_STARTTLS:true}}")
    private boolean smtpStarttls = true;

    @Value("${app.mail.from:${MAIL_FROM:}}")
    private String mailFrom;

    @Value("${app.mail.from-name:${MAIL_FROM_NAME:" + DEFAULT_FROM_NAME + "}}")
    private String mailFromName;

    @Value("${app.mail.enabled:${MAIL_ENABLED:true}}")
    private boolean mailEnabled = true;

    @Value("${app.mail.fallback-on-error:${MAIL_FALLBACK_ON_ERROR:true}}")
    private boolean fallbackOnError = true;

    @Autowired
    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider, Environment environment) {
        this.mailSenderProvider = mailSenderProvider;
        this.directMailSender = null;
        this.environment = environment;
    }

    public EmailService(JavaMailSender mailSender) {
        this.mailSenderProvider = null;
        this.directMailSender = mailSender;
        this.environment = null;
    }

    @PostConstruct
    void initAndValidateMailSettings() {
        JavaMailSender sender = resolveMailSender();
        if (sender instanceof JavaMailSenderImpl impl) {
            impl.setDefaultEncoding(StandardCharsets.UTF_8.name());
            String cleanedHost = cleanValue(mailHost);
            if (!cleanedHost.isEmpty()) {
                impl.setHost(cleanedHost);
            }
            if (mailPort > 0) {
                impl.setPort(mailPort);
            }
            String cleanedUsername = cleanValue(mailUsername);
            if (!cleanedUsername.isEmpty()) {
                impl.setUsername(cleanedUsername);
            }
            String cleanedPassword = cleanValue(mailPassword);
            if (!cleanedPassword.isEmpty()) {
                impl.setPassword(cleanedPassword);
            }
            Properties props = impl.getJavaMailProperties();
            props.putIfAbsent("mail.smtp.auth", String.valueOf(smtpAuth));
            props.putIfAbsent("mail.smtp.starttls.enable", String.valueOf(smtpStarttls));
        }

        if (!isMailConfigured()) {
            log.info("Chế độ OTP Email: SMTP chưa bật hoặc thiếu cấu hình (enabled={}, host={}, port={}, from={}, smtpAuth={}, smtpStarttls={}). "
                    + "OTP sẽ hiển thị qua log/màn hình hỗ trợ.",
                    mailEnabled, cleanValue(mailHost), mailPort, resolveFromAddress(), smtpAuth, smtpStarttls);
            return;
        }
        log.info("Cấu hình Gmail SMTP sẵn sàng: host={}, port={}, from={}, fromName={}, smtpAuth={}, smtpStarttls={}, fallbackOnError={}",
                cleanValue(mailHost), mailPort, resolveFromAddress(), resolveFromName(), smtpAuth, smtpStarttls, fallbackOnError);
    }

    /**
     * Checks whether SMTP email delivery is enabled and configured with non-placeholder credentials.
     */
    public boolean isMailConfigured() {
        if (!mailEnabled || resolveMailSender() == null) {
            return false;
        }
        if (isBlankOrPlaceholder(mailHost)) {
            return false;
        }
        if (smtpAuth && (isBlankOrPlaceholder(mailUsername) || isBlankOrPlaceholder(mailPassword))) {
            return false;
        }
        String fromAddress = resolveFromAddress();
        return !isBlankOrPlaceholder(fromAddress) && fromAddress.contains("@");
    }

    @Override
    public void sendLoginOtp(String email, int otp, String roleName) {
        sendLoginOtpWithStatus(email, otp, roleName);
    }

    @Override
    public boolean sendLoginOtpWithStatus(String email, int otp, String roleName) {
        if (email == null || email.isBlank()) {
            throw new RuntimeException("Tài khoản chưa có email hợp lệ để nhận mã OTP.");
        }

        if (!isMailConfigured()) {
            if (isDevOrLocalProfile()) {
                log.info("SMTP chưa cấu hình trong môi trường hiện tại; OTP đăng nhập cho {} ({}): {}", roleName, email, otp);
            } else {
                log.info("SMTP chưa cấu hình trong môi trường hiện tại; đã tạo OTP đăng nhập cho {} ({})", roleName, email);
            }
            return false;
        }

        String subject = "Mã OTP xác nhận đăng nhập - " + DEFAULT_FROM_NAME;
        String textContent = "Kính gửi Quý khách / " + roleName + ",\n\n"
                + "Mã OTP để xác nhận đăng nhập vào hệ thống " + DEFAULT_FROM_NAME + " của bạn là: " + otp + "\n\n"
                + "Mã OTP này có hiệu lực trong vòng 5 phút.\n"
                + "Vui lòng tuyệt đối không chia sẻ mã này cho bất kỳ ai vì lý do an toàn bảo mật tài khoản.\n\n"
                + "Trân trọng,\n"
                + DEFAULT_FROM_NAME;

        try {
            sendViaSmtp(email.trim(), subject, textContent, "OTP đăng nhập");
            return true;
        } catch (Exception e) {
            log.error("Lỗi gửi email OTP qua SMTP tới {}: {}", email, e.getMessage(), e);
            if (fallbackOnError) {
                if (isDevOrLocalProfile()) {
                    log.warn("Kích hoạt chế độ dự phòng OTP (MAIL_FALLBACK_ON_ERROR=true) cho {} ({}): {}", roleName, email, otp);
                } else {
                    log.warn("Kích hoạt chế độ dự phòng OTP (MAIL_FALLBACK_ON_ERROR=true) cho {} ({})", roleName, email);
                }
            }
            return false;
        }
    }

    @Override
    public boolean sendDoctorActionOtpWithStatus(
            String email,
            int otp,
            String subjectTitle,
            String actionDescription) {
        if (email == null || email.isBlank()) {
            throw new RuntimeException("Vui lòng nhập email hợp lệ để nhận mã OTP.");
        }

        if (!isMailConfigured()) {
            if (isDevOrLocalProfile()) {
                log.info("SMTP chưa cấu hình; OTP {} cho Bác sĩ ({}): {}", actionDescription, email, otp);
            } else {
                log.info("SMTP chưa cấu hình; đã tạo OTP {} cho Bác sĩ ({})", actionDescription, email);
            }
            return false;
        }

        String subject = subjectTitle + " - " + DEFAULT_FROM_NAME;
        String textContent = "Kính gửi Bác sĩ,\n\n"
                + "Mã OTP 6 chữ số để " + actionDescription + " tại hệ thống " + DEFAULT_FROM_NAME + " là: " + otp + "\n\n"
                + "Mã OTP có hiệu lực trong vòng 5 phút.\n"
                + "Vui lòng không chia sẻ mã này cho bất kỳ ai để bảo mật tài khoản.\n\n"
                + "Trân trọng,\n"
                + DEFAULT_FROM_NAME;

        try {
            sendViaSmtp(email.trim(), subject, textContent, "OTP " + actionDescription);
            return true;
        } catch (Exception e) {
            log.error("Lỗi gửi email OTP ({}) qua SMTP tới {}: {}", actionDescription, email, e.getMessage(), e);
            if (fallbackOnError) {
                log.warn("Kích hoạt dự phòng OTP ({}) cho {} (MAIL_FALLBACK_ON_ERROR=true)", actionDescription, email);
                return false;
            }
            throw new RuntimeException("Không thể gửi email OTP qua SMTP. Vui lòng kiểm tra cấu hình MAIL_USERNAME / MAIL_PASSWORD.");
        }
    }

    private boolean isDevOrLocalProfile() {
        return environment != null && Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> "dev".equalsIgnoreCase(p) || "local".equalsIgnoreCase(p));
    }

    @Async
    public void sendAppointmentConfirmationAsync(
            Long appointmentId,
            String toEmail,
            String patientName,
            String doctorName,
            LocalDate date,
            LocalTime startTime,
            boolean isReschedule) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        String subject = isReschedule
                ? "Cập nhật đổi giờ lịch hẹn #" + appointmentId + " - " + DEFAULT_FROM_NAME
                : "Xác nhận đặt lịch khám #" + appointmentId + " - " + DEFAULT_FROM_NAME;
        String dateStr = date != null ? date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : "--";
        String timeStr = startTime != null ? startTime.format(DateTimeFormatter.ofPattern("HH:mm")) : "--:--";
        String doctorDisplay = (doctorName != null && !doctorName.isBlank()) ? "BS. " + doctorName : "Hệ thống sắp xếp";

        String body = "Kính gửi " + (patientName != null && !patientName.isBlank() ? patientName : "Quý khách") + ",\n\n"
                + (isReschedule
                        ? "Lịch hẹn khám của Quý khách tại " + DEFAULT_FROM_NAME + " đã được đổi giờ thành công.\n\n"
                        : DEFAULT_FROM_NAME + " xác nhận Quý khách đã đặt lịch khám thành công.\n\n")
                + "Thông tin lịch hẹn:\n"
                + "- Mã lịch hẹn: #" + appointmentId + "\n"
                + "- Bác sĩ phụ trách: " + doctorDisplay + "\n"
                + "- Ngày & Giờ khám: " + dateStr + " lúc " + timeStr + "\n"
                + "- Địa chỉ: 215 Hồng Bàng, Phường 11, Quận 5, TP.HCM\n\n"
                + "Lưu ý: Vui lòng mang theo CCCD/BHYT (nếu có) và đến trước giờ hẹn 15 phút để làm thủ tục tiếp đón.\n\n"
                + "Trân trọng,\n"
                + DEFAULT_FROM_NAME;

        sendPlainAppointmentEmail(toEmail.trim(), subject, body, "xác nhận lịch hẹn #" + appointmentId);
    }

    public boolean sendAppointmentReminder(Appoinment appointment) {
        if (appointment == null || appointment.getEmail() == null || appointment.getEmail().isBlank()) {
            return false;
        }
        Long id = appointment.getAppoinments_id();
        String dateStr = appointment.getDate() != null
                ? appointment.getDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                : "--";
        String timeStr = appointment.getStartTime() != null
                ? appointment.getStartTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                : "--:--";
        String doctorDisplay = (appointment.getDoctorUsername() != null && !appointment.getDoctorUsername().isBlank())
                ? "BS. " + appointment.getDoctorUsername()
                : "Hệ thống sắp xếp";

        String subject = "Nhắc lịch khám sắp tới #" + id + " - " + DEFAULT_FROM_NAME;
        String body = "Kính gửi " + (appointment.getPatientName() != null ? appointment.getPatientName() : "Quý khách") + ",\n\n"
                + DEFAULT_FROM_NAME + " xin nhắc Quý khách có lịch hẹn khám sắp tới trong vòng 24 giờ:\n"
                + "- Mã lịch hẹn: #" + id + "\n"
                + "- Bác sĩ phụ trách: " + doctorDisplay + "\n"
                + "- Ngày & Giờ khám: " + dateStr + " lúc " + timeStr + "\n"
                + "- Địa chỉ: 215 Hồng Bàng, Phường 11, Quận 5, TP.HCM\n\n"
                + "Lưu ý: Vui lòng đến trước giờ hẹn 15 phút và mang theo CCCD/BHYT (nếu có).\n\n"
                + "Trân trọng,\n"
                + DEFAULT_FROM_NAME;

        return sendPlainAppointmentEmail(appointment.getEmail().trim(), subject, body, "nhắc lịch hẹn #" + id);
    }

    public boolean sendFollowUpReminder(Medical_records record, String toEmail) {
        if (record == null || record.getFollowUpDate() == null || toEmail == null || toEmail.isBlank()) {
            return false;
        }
        String followUpStr = record.getFollowUpDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String patientDisplay = (record.getPatientName() != null && !record.getPatientName().isBlank())
                ? record.getPatientName()
                : "Quý khách";
        String doctorDisplay = (record.getDoctorName() != null && !record.getDoctorName().isBlank())
                ? "BS. " + record.getDoctorName()
                : "Bác sĩ điều trị";

        String subject = "Nhắc lịch tái khám ngày " + followUpStr + " - " + DEFAULT_FROM_NAME;
        String body = "Kính gửi " + patientDisplay + ",\n\n"
                + DEFAULT_FROM_NAME + " xin nhắc Quý khách lịch tái khám theo phiếu khám #MED-" + record.getMedical_id() + ":\n"
                + "- Ngày tái khám dự kiến: " + followUpStr + "\n"
                + "- Bác sĩ phụ trách: " + doctorDisplay + "\n"
                + (record.getDiagnosis() != null && !record.getDiagnosis().isBlank()
                        ? "- Chẩn đoán lần trước: " + record.getDiagnosis() + "\n"
                        : "")
                + "- Địa chỉ: 215 Hồng Bàng, Phường 11, Quận 5, TP.HCM\n\n"
                + "Quý khách vui lòng đặt khung giờ phù hợp trên hệ thống hoặc mang theo đơn thuốc cũ khi đến khám.\n\n"
                + "Trân trọng,\n"
                + DEFAULT_FROM_NAME;

        return sendPlainAppointmentEmail(toEmail.trim(), subject, body, "nhắc tái khám #MED-" + record.getMedical_id());
    }

    private boolean sendPlainAppointmentEmail(String toEmail, String subject, String body, String contextLabel) {
        if (!isMailConfigured()) {
            log.info("SMTP chưa cấu hình; bỏ qua gửi email {} tới {}", contextLabel, toEmail);
            return false;
        }
        try {
            sendViaSmtp(toEmail, subject, body, contextLabel);
            return true;
        } catch (Exception e) {
            log.error("Lỗi gửi email {} qua SMTP tới {}: {}", contextLabel, toEmail, e.getMessage(), e);
            return false;
        }
    }

    private void sendViaSmtp(String toEmail, String subject, String textContent, String contextLabel)
            throws Exception {
        JavaMailSender sender = resolveMailSender();
        if (sender == null) {
            throw new IllegalStateException("JavaMailSender chưa được khởi tạo");
        }

        String fromEmail = resolveFromAddress();
        String fromName = resolveFromName();

        MimeMessage mimeMessage = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, false, StandardCharsets.UTF_8.name());
        helper.setFrom(new InternetAddress(fromEmail, fromName, StandardCharsets.UTF_8.name()));
        helper.setTo(toEmail);
        helper.setSubject(subject);
        helper.setText(textContent, false);

        sender.send(mimeMessage);
        log.info("Đã gửi email {} tới {} qua SMTP ({})", contextLabel, toEmail, cleanValue(mailHost));
    }

    private JavaMailSender resolveMailSender() {
        if (directMailSender != null) {
            return directMailSender;
        }
        return mailSenderProvider != null ? mailSenderProvider.getIfAvailable() : null;
    }

    private String resolveFromAddress() {
        String cleanedFrom = cleanValue(mailFrom);
        if (!isBlankOrPlaceholder(cleanedFrom)) {
            return cleanedFrom;
        }
        return cleanValue(mailUsername);
    }

    private String resolveFromName() {
        String cleaned = cleanValue(mailFromName);
        return cleaned.isEmpty() ? DEFAULT_FROM_NAME : cleaned;
    }

    private static boolean isBlankOrPlaceholder(String value) {
        String cleaned = cleanValue(value);
        if (cleaned.isEmpty()) {
            return true;
        }
        String lower = cleaned.toLowerCase(Locale.ROOT);
        return PLACEHOLDER_VALUES.contains(lower) || (lower.startsWith("<") && lower.endsWith(">"));
    }

    private static String cleanValue(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 2
                && ((trimmed.startsWith("\"") && trimmed.endsWith("\""))
                        || (trimmed.startsWith("'") && trimmed.endsWith("'")))) {
            return trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed;
    }
}
