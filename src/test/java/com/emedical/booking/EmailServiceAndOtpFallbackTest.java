package com.emedical.booking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.AppointmentStatus;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.AppointmentReminderScheduler;
import com.emedical.booking.service.EmailService;
import com.emedical.booking.service.OtpService;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

class EmailServiceAndOtpFallbackTest {

    @SuppressWarnings("unchecked")
    private OtpService createOtpService(EmailService emailService, StringRedisTemplate redisTemplate) {
        ObjectProvider<StringRedisTemplate> redisProvider = mock(ObjectProvider.class);
        when(redisProvider.getIfAvailable()).thenReturn(redisTemplate);
        return new OtpService(emailService, redisProvider);
    }

    private OtpService createOtpService(EmailService emailService) {
        return createOtpService(emailService, null);
    }

    private EmailService createEmailService(
            JavaMailSender mailSender,
            boolean enabled,
            boolean fallbackOnError,
            String host,
            String username,
            String password,
            String mailFrom) {
        EmailService service = new EmailService(mailSender);
        ReflectionTestUtils.setField(service, "mailEnabled", enabled);
        ReflectionTestUtils.setField(service, "fallbackOnError", fallbackOnError);
        ReflectionTestUtils.setField(service, "mailHost", host);
        ReflectionTestUtils.setField(service, "mailPort", 587);
        ReflectionTestUtils.setField(service, "mailUsername", username);
        ReflectionTestUtils.setField(service, "mailPassword", password);
        ReflectionTestUtils.setField(service, "smtpAuth", true);
        ReflectionTestUtils.setField(service, "smtpStarttls", true);
        ReflectionTestUtils.setField(service, "mailFrom", mailFrom);
        ReflectionTestUtils.setField(service, "mailFromName", "Phòng khám Đa khoa MediSession");
        return service;
    }

    private JavaMailSender mockMailSender() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        return mailSender;
    }

    @Test
    void placeholderCredentialsFromEnvExampleAreTreatedAsUnconfigured() {
        JavaMailSender mailSender = mockMailSender();
        EmailService service = createEmailService(
                mailSender,
                true,
                true,
                "smtp.gmail.com",
                "your_email@gmail.com",
                "your_gmail_app_password",
                "your_email@gmail.com");

        assertFalse(service.isMailConfigured());
        assertFalse(service.sendLoginOtpWithStatus("user@example.com", 123456, "Bệnh nhân"));
        verifyNoInteractions(mailSender);
    }

    @Test
    void emptyMailFromDefaultsToMailUsername() throws Exception {
        JavaMailSender mailSender = mockMailSender();
        EmailService service = createEmailService(
                mailSender,
                true,
                true,
                "smtp.gmail.com",
                "clinic@gmail.com",
                "abcd efgh ijkl mnop",
                "");

        assertTrue(service.isMailConfigured());
        assertTrue(service.sendLoginOtpWithStatus("patient@gmail.com", 654321, "Bệnh nhân"));

        ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(messageCaptor.capture());
        MimeMessage sent = messageCaptor.getValue();
        assertTrue(sent.getFrom()[0].toString().contains("clinic@gmail.com"));
    }

    @Test
    void smtpSucceedsWithUtf8AndDeliversOtp() throws Exception {
        JavaMailSender mailSender = mockMailSender();
        EmailService service = createEmailService(
                mailSender,
                true,
                true,
                "smtp.gmail.com",
                "clinic@medisession.vn",
                "app-password-1234",
                "clinic@medisession.vn");

        assertTrue(service.isMailConfigured());
        OtpService otpService = createOtpService(service);

        int otp = otpService.issueLoginOtp(OtpService.USER_SCOPE, "patient1", "patient1@gmail.com", "Bệnh nhân");
        assertTrue(otp >= 100000 && otp <= 999999);
        assertTrue(otpService.isOtpEmailDelivered(OtpService.USER_SCOPE, "patient1"));

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(captor.capture());
        MimeMessage msg = captor.getValue();
        assertEquals("Mã OTP xác nhận đăng nhập - Phòng khám Đa khoa MediSession", msg.getSubject());
        assertTrue(msg.getContent().toString().contains(String.valueOf(otp)));
    }

    @Test
    void smtpFailureFallsBackCleanlyWhenFallbackEnabled() {
        JavaMailSender mailSender = mockMailSender();
        doThrow(new MailSendException("SMTP auth failed")).when(mailSender).send(any(MimeMessage.class));

        EmailService service = createEmailService(
                mailSender,
                true,
                true,
                "smtp.gmail.com",
                "clinic@medisession.vn",
                "invalid-app-password",
                "clinic@medisession.vn");

        OtpService otpService = createOtpService(service);
        int otp = otpService.issueLoginOtp(
                OtpService.USER_SCOPE,
                "camnhung",
                "lyhongcamnhung07@gmail.com",
                "Bệnh nhân");

        assertFalse(otpService.isOtpEmailDelivered(OtpService.USER_SCOPE, "camnhung"));
        assertEquals(otp, otpService.getLoginOtp(OtpService.USER_SCOPE, "camnhung"));

        assertDoesNotThrow(() -> otpService.verifyAndConsumeOtp(
                OtpService.USER_SCOPE,
                "camnhung",
                "lyhongcamnhung07@gmail.com",
                otp));
        assertNull(otpService.getLoginOtp(OtpService.USER_SCOPE, "camnhung"));
    }

    @Test
    void smtpFailureReturnsFalseWithoutSwallowingWhenFallbackDisabled() {
        JavaMailSender mailSender = mockMailSender();
        doThrow(new MailSendException("535-5.7.8 Username and Password not accepted"))
                .when(mailSender).send(any(MimeMessage.class));

        EmailService service = createEmailService(
                mailSender,
                true,
                false,
                "smtp.gmail.com",
                "clinic@medisession.vn",
                "bad-password",
                "clinic@medisession.vn");

        boolean delivered = service.sendLoginOtpWithStatus("lyhongcamnhung07@gmail.com", 123456, "Bệnh nhân");
        assertFalse(delivered);
        verify(mailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void appointmentConfirmationAndReminderUseSmtpUtf8() throws Exception {
        JavaMailSender mailSender = mockMailSender();
        EmailService emailService = createEmailService(
                mailSender,
                true,
                true,
                "smtp.gmail.com",
                "clinic@medisession.vn",
                "app-password-1234",
                "clinic@medisession.vn");

        emailService.sendAppointmentConfirmationAsync(
                101L,
                "patient@test.vn",
                "Nguyễn Thị Hoa",
                "Trần Văn An",
                LocalDate.of(2026, 12, 20),
                LocalTime.of(9, 30),
                false);

        LocalDate today = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        LocalTime soonTime = LocalTime.now(AppoinmentService.CLINIC_ZONE).plusHours(2);
        LocalDate targetDate = soonTime.isBefore(LocalTime.now(AppoinmentService.CLINIC_ZONE))
                ? today.plusDays(1)
                : today;

        Appoinment upcoming = Appoinment.builder()
                .appoinments_id(99L)
                .patientName("Bệnh nhân Nhắc Lịch")
                .email("patient@test.vn")
                .doctorUsername("bs_an")
                .date(targetDate)
                .startTime(soonTime)
                .status(AppointmentStatus.CONFIRMED.name())
                .reminderSent(false)
                .build();

        AppoinmentRepository repo = mock(AppoinmentRepository.class);
        when(repo.findAppointmentsForReminder(any(), any(), any())).thenReturn(List.of(upcoming));

        AppointmentReminderScheduler scheduler = new AppointmentReminderScheduler(repo, emailService);
        scheduler.sendUpcomingAppointmentReminders();

        assertTrue(upcoming.isReminderSent());
        verify(mailSender, times(2)).send(any(MimeMessage.class));
        verify(repo, times(1)).save(upcoming);
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisConnectionFailureFallsBackToCaffeineAndConsumesOtpOnce() {
        JavaMailSender mailSender = mockMailSender();
        EmailService emailService = createEmailService(
                mailSender,
                false,
                true,
                "smtp.gmail.com",
                "clinic@medisession.vn",
                "app-password",
                "clinic@medisession.vn");

        StringRedisTemplate brokenRedis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(brokenRedis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));
        doThrow(new RedisConnectionFailureException("Redis down"))
                .when(valueOps).set(anyString(), anyString(), any());
        when(valueOps.increment(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));

        OtpService otpService = createOtpService(emailService, brokenRedis);
        int otp = otpService.issueLoginOtp(OtpService.USER_SCOPE, "redis_fallback", "fallback@test.vn", "Bệnh nhân", "10.0.0.1");

        assertEquals(otp, otpService.getLoginOtp(OtpService.USER_SCOPE, "redis_fallback"));
        otpService.verifyAndConsumeOtp(OtpService.USER_SCOPE, "redis_fallback", "fallback@test.vn", otp);

        // OTP bị xóa ngay khi xác thực thành công, không thể dùng lại
        assertNull(otpService.getLoginOtp(OtpService.USER_SCOPE, "redis_fallback"));
        assertThrows(RuntimeException.class, () ->
                otpService.verifyAndConsumeOtp(OtpService.USER_SCOPE, "redis_fallback", "fallback@test.vn", otp));
    }

    @Test
    void rateLimitBlocksMoreThanFiveOtpRequestsPerEmailOrIpInTenMinutes() {
        JavaMailSender mailSender = mockMailSender();
        EmailService emailService = createEmailService(
                mailSender,
                false,
                true,
                "smtp.gmail.com",
                "clinic@medisession.vn",
                "app-password",
                "clinic@medisession.vn");

        OtpService otpService = createOtpService(emailService);

        for (int i = 0; i < OtpService.MAX_OTP_REQUESTS_PER_WINDOW; i++) {
            otpService.issueLoginOtp(OtpService.USER_SCOPE, "spam_user", "spam@test.vn", "Bệnh nhân", "192.168.1.10");
        }

        // Lần thứ 6 cùng email (khác IP) bị chặn
        RuntimeException emailEx = assertThrows(RuntimeException.class, () ->
                otpService.issueLoginOtp(OtpService.USER_SCOPE, "spam_user", "spam@test.vn", "Bệnh nhân", "192.168.1.99"));
        assertTrue(emailEx.getMessage().contains("quá 5 lần"));

        // Lần thứ 6 cùng IP (khác email) cũng bị chặn
        RuntimeException ipEx = assertThrows(RuntimeException.class, () ->
                otpService.issueLoginOtp(OtpService.USER_SCOPE, "other_user", "other@test.vn", "Bệnh nhân", "192.168.1.10"));
        assertTrue(ipEx.getMessage().contains("quá 5 lần"));
    }
}
