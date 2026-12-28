package com.emedical.booking.service.notification;

public interface OtpNotificationSender {

    void sendLoginOtp(String recipient, int otp, String roleName);

    /**
     * Sends a login OTP notification and returns {@code true} if an external delivery
     * channel (e.g. SMTP email) succeeded, or {@code false} when running in fallback/dev mode.
     */
    default boolean sendLoginOtpWithStatus(String recipient, int otp, String roleName) {
        sendLoginOtp(recipient, otp, roleName);
        return true;
    }

    default boolean sendDoctorActionOtpWithStatus(
            String recipient,
            int otp,
            String subject,
            String actionTitle) {
        return sendLoginOtpWithStatus(recipient, otp, "Bác sĩ");
    }
}
