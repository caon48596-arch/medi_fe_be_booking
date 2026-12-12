package com.emedical.booking.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.emedical.booking.dto.UserDTO.OtpData;
import com.emedical.booking.service.notification.OtpNotificationSender;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class OtpService {

    public static final String USER_SCOPE = "USER";
    public static final String DOCTOR_SCOPE = "DOCTOR";

    public static final long OTP_TTL_SECONDS = 300L;
    public static final int MAX_ATTEMPTS = OtpData.MAX_ATTEMPTS;
    public static final int MAX_OTP_REQUESTS_PER_WINDOW = 5;
    public static final long RATE_LIMIT_WINDOW_SECONDS = 600L;

    private static final String REDIS_KEY_PREFIX = "emedical:otp:";
    private static final String REDIS_RATE_LIMIT_PREFIX = "emedical:otp:rate:";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OtpNotificationSender otpNotificationSender;
    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;

    private final Cache<String, OtpData> otpFallbackCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(OTP_TTL_SECONDS))
            .maximumSize(10_000)
            .build();

    private final Cache<String, Boolean> lastEmailDelivered = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(OTP_TTL_SECONDS))
            .maximumSize(10_000)
            .build();

    private final Cache<String, AtomicInteger> rateLimitFallbackCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(RATE_LIMIT_WINDOW_SECONDS))
            .maximumSize(20_000)
            .build();

    public int issueLoginOtp(String scope, String username, String email, String roleDisplayName) {
        return issueLoginOtp(scope, username, email, roleDisplayName, null);
    }

    public int issueLoginOtp(String scope, String username, String email, String roleDisplayName, String clientIp) {
        enforceRateLimit(email, clientIp);

        int otp = 100000 + SECURE_RANDOM.nextInt(900000);
        OtpData otpData = new OtpData(otp, System.currentTimeMillis() + (OTP_TTL_SECONDS * 1000L), 0);

        saveOtpEntry(buildKey(scope, username), otpData);
        if (email != null && !email.isBlank()) {
            saveOtpEntry(buildKey(scope, email), otpData);
        }

        boolean deliveredByEmail;
        try {
            deliveredByEmail = otpNotificationSender.sendLoginOtpWithStatus(email, otp, roleDisplayName);
        } catch (RuntimeException ex) {
            clearOtp(scope, username, email);
            throw ex;
        }
        lastEmailDelivered.put(buildKey(scope, username), deliveredByEmail);
        if (email != null && !email.isBlank()) {
            lastEmailDelivered.put(buildKey(scope, email), deliveredByEmail);
        }
        log.info("Đã sinh mã OTP đăng nhập cho {} {} ({}, emailSent={})", roleDisplayName, username, email, deliveredByEmail);
        if (!deliveredByEmail) {
            log.warn("[OTP FALLBACK] {} {} ({}) - Mã OTP đăng nhập: {}", roleDisplayName, username, email, otp);
        }
        return otp;
    }

    public boolean isOtpEmailDelivered(String scope, String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(lastEmailDelivered.getIfPresent(buildKey(scope, identifier)));
    }

    public String buildOtpPendingMessage(
            String rolePrefix,
            String maskedEmail,
            Integer otp,
            boolean mailSent,
            boolean smtpConfigured) {
        if (mailSent) {
            return rolePrefix + " Mã OTP đã được gửi về email " + maskedEmail
                    + ". Vui lòng kiểm tra hộp thư đến (hoặc thư rác).";
        }
        if (smtpConfigured) {
            return rolePrefix + " Không gửi được email qua SMTP (kiểm tra Mật khẩu ứng dụng Gmail). "
                    + "Vui lòng kiểm tra log hệ thống hoặc liên hệ quản trị viên.";
        }
        return rolePrefix + " Hệ thống chưa cấu hình SMTP, mã OTP đã được ghi nhận trên log hệ thống.";
    }

    public Integer getLoginOtp(String scope, String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        OtpData data = loadOtpEntry(buildKey(scope, identifier));
        if (data == null || data.isExpired()) {
            return null;
        }
        return data.getOtp();
    }

    public void verifyAndConsumeOtp(String scope, String primaryIdentifier, String secondaryIdentifier, Integer otp) {
        if (primaryIdentifier == null || primaryIdentifier.isBlank()) {
            throw new RuntimeException("Tên đăng nhập hoặc email không được để trống");
        }
        if (otp == null) {
            throw new RuntimeException("Vui lòng nhập mã OTP xác nhận đăng nhập");
        }

        String primaryKey = buildKey(scope, primaryIdentifier);
        OtpData otpData = loadOtpEntry(primaryKey);
        if (otpData == null && secondaryIdentifier != null && !secondaryIdentifier.isBlank()) {
            otpData = loadOtpEntry(buildKey(scope, secondaryIdentifier));
        }

        if (otpData == null) {
            throw new RuntimeException("Mã OTP không tồn tại hoặc phiên đăng nhập đã hết hạn. Vui lòng thử đăng nhập lại.");
        }

        if (otpData.isExpired()) {
            clearOtp(scope, primaryIdentifier, secondaryIdentifier);
            throw new RuntimeException("Mã OTP đã hết hiệu lực. Vui lòng bấm gửi lại mã để nhận mã mới.");
        }

        int currentAttempts = otpData.getAttempts() == null ? 0 : otpData.getAttempts();
        if (currentAttempts >= MAX_ATTEMPTS) {
            clearOtp(scope, primaryIdentifier, secondaryIdentifier);
            throw new RuntimeException("Mã OTP đã bị khóa do nhập sai quá " + MAX_ATTEMPTS + " lần. Vui lòng đăng nhập lại.");
        }

        if (!isOtpEqualConstantTime(otpData.getOtp(), otp)) {
            otpData.increaseAttempt();
            if (otpData.getAttempts() >= MAX_ATTEMPTS) {
                clearOtp(scope, primaryIdentifier, secondaryIdentifier);
                throw new RuntimeException("Mã OTP không chính xác. Bạn đã nhập sai quá " + MAX_ATTEMPTS + " lần, vui lòng đăng nhập lại.");
            }
            saveOtpEntry(primaryKey, otpData);
            if (secondaryIdentifier != null && !secondaryIdentifier.isBlank()) {
                saveOtpEntry(buildKey(scope, secondaryIdentifier), otpData);
            }
            throw new RuntimeException("Mã OTP không chính xác. Vui lòng kiểm tra và thử lại.");
        }

        clearOtp(scope, primaryIdentifier, secondaryIdentifier);
    }

    public void clearOtp(String scope, String... identifiers) {
        if (identifiers == null) {
            return;
        }
        StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
        for (String id : identifiers) {
            if (id != null && !id.isBlank()) {
                String key = buildKey(scope, id);
                otpFallbackCache.invalidate(key);
                lastEmailDelivered.invalidate(key);
                if (redis != null) {
                    try {
                        redis.delete(REDIS_KEY_PREFIX + key);
                    } catch (Exception e) {
                        log.debug("Bỏ qua lỗi xóa OTP trên Redis ({}): {}", key, e.getMessage());
                    }
                }
            }
        }
    }

    public void clearRateLimits() {
        rateLimitFallbackCache.invalidateAll();
    }

    public String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return email != null ? email : "email";
        }
        String[] parts = email.split("@");
        String name = parts[0];
        if (name.length() <= 3) {
            return name.charAt(0) + "***@" + parts[1];
        }
        return name.substring(0, 2) + "***" + name.charAt(name.length() - 1) + "@" + parts[1];
    }

    private void enforceRateLimit(String email, String clientIp) {
        if (email != null && !email.isBlank()) {
            checkAndIncrementRateLimit("email:" + email.trim().toLowerCase(Locale.ROOT));
        }
        if (clientIp != null && !clientIp.isBlank()) {
            checkAndIncrementRateLimit("ip:" + clientIp.trim());
        }
    }

    private void checkAndIncrementRateLimit(String rateKey) {
        StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            try {
                String fullKey = REDIS_RATE_LIMIT_PREFIX + rateKey;
                Long count = redis.opsForValue().increment(fullKey);
                if (count != null && count == 1L) {
                    redis.expire(fullKey, Duration.ofSeconds(RATE_LIMIT_WINDOW_SECONDS));
                }
                if (count != null && count > MAX_OTP_REQUESTS_PER_WINDOW) {
                    throw new RuntimeException("Bạn đã yêu cầu gửi mã OTP quá " + MAX_OTP_REQUESTS_PER_WINDOW
                            + " lần trong 10 phút. Vui lòng thử lại sau ít phút.");
                }
                return;
            } catch (RuntimeException ex) {
                if (ex.getMessage() != null && ex.getMessage().contains("quá " + MAX_OTP_REQUESTS_PER_WINDOW + " lần")) {
                    throw ex;
                }
                log.debug("Redis không khả dụng khi kiểm tra rate limit OTP ({}), fallback Caffeine: {}", rateKey, ex.getMessage());
            }
        }

        AtomicInteger counter = rateLimitFallbackCache.get(rateKey, k -> new AtomicInteger(0));
        int count = counter != null ? counter.incrementAndGet() : 1;
        if (count > MAX_OTP_REQUESTS_PER_WINDOW) {
            throw new RuntimeException("Bạn đã yêu cầu gửi mã OTP quá " + MAX_OTP_REQUESTS_PER_WINDOW
                    + " lần trong 10 phút. Vui lòng thử lại sau ít phút.");
        }
    }

    private boolean isOtpEqualConstantTime(Integer expectedOtp, Integer providedOtp) {
        if (expectedOtp == null || providedOtp == null) {
            return false;
        }
        byte[] expectedBytes = String.valueOf(expectedOtp).getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = String.valueOf(providedOtp).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, providedBytes);
    }

    private void saveOtpEntry(String key, OtpData otpData) {
        StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            try {
                long remainingMs = otpData.getExpireTime() != null
                        ? Math.max(1000L, otpData.getExpireTime() - System.currentTimeMillis())
                        : OTP_TTL_SECONDS * 1000L;
                int attempts = otpData.getAttempts() == null ? 0 : otpData.getAttempts();
                redis.opsForValue().set(
                        REDIS_KEY_PREFIX + key,
                        otpData.getOtp() + ":" + attempts,
                        Duration.ofMillis(remainingMs));
                otpFallbackCache.invalidate(key);
                return;
            } catch (Exception e) {
                log.debug("Redis không khả dụng khi lưu OTP ({}), fallback sang Caffeine: {}", key, e.getMessage());
            }
        }
        otpFallbackCache.put(key, otpData);
    }

    private OtpData loadOtpEntry(String key) {
        StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            try {
                String value = redis.opsForValue().get(REDIS_KEY_PREFIX + key);
                if (value != null && !value.isBlank()) {
                    Long ttlSeconds = redis.getExpire(REDIS_KEY_PREFIX + key);
                    long remainingMs = (ttlSeconds != null && ttlSeconds > 0)
                            ? ttlSeconds * 1000L
                            : OTP_TTL_SECONDS * 1000L;
                    String[] parts = value.trim().split(":");
                    int otp = Integer.parseInt(parts[0].trim());
                    int attempts = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
                    return new OtpData(
                            otp,
                            System.currentTimeMillis() + remainingMs,
                            attempts);
                }
            } catch (Exception e) {
                log.debug("Redis không khả dụng khi đọc OTP ({}), fallback sang Caffeine: {}", key, e.getMessage());
            }
        }
        return otpFallbackCache.getIfPresent(key);
    }

    public static String extractClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            String firstIp = forwardedFor.split(",")[0].trim();
            if (!firstIp.isEmpty()) {
                return firstIp;
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr.trim() : null;
    }

    private String buildKey(String scope, String identifier) {
        return scope + ":" + identifier.trim().toLowerCase(Locale.ROOT);
    }
}
