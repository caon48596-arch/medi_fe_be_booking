package com.emedical.booking.Controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.dto.UserDTO.LoginResponse;
import com.emedical.booking.dto.UserDTO.VerifyOtpRequest;
import com.emedical.booking.entity.User;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/auth", "/api/auth"})
@RequiredArgsConstructor
public class AuthController {

    private final DoctorService doctorService;
    private final DoctorController doctorController;
    private final UserController userController;
    private final UserService userService;

    @PostMapping("/login")
    public ResponseEntity<ResponseDTO<LoginResponse>> login(
            @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String identifier = request != null ? request.getUsername() : null;
        String portal = request != null && request.getPortal() != null
                ? request.getPortal().trim().toUpperCase()
                : "";

        if ("DOCTOR".equals(portal)) {
            if (doctorService.existsByUsernameOrEmail(identifier)) {
                return doctorController.login(request, httpRequest, httpResponse);
            }
            User matchedUser = userService.findByLoginIdentifier(identifier).orElse(null);
            if (matchedUser != null && ("ROLE_ADMIN".equalsIgnoreCase(matchedUser.getRole())
                    || "ROLE_STAFF".equalsIgnoreCase(matchedUser.getRole()))) {
                return userController.loginUser(request, httpRequest, httpResponse);
            }
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                    new ResponseDTO<>(false, "Tài khoản này không có quyền Bác sĩ/Nhân viên/Quản trị", null));
        }

        if (doctorService.existsByUsernameOrEmail(identifier)) {
            return doctorController.login(request, httpRequest, httpResponse);
        }
        return userController.loginUser(request, httpRequest, httpResponse);
    }

    @PostMapping("/verify-login-otp")
    public ResponseEntity<ResponseDTO<LoginResponse>> verifyLoginOtp(
            @RequestBody VerifyOtpRequest verifyRequest,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String identifier = verifyRequest != null && verifyRequest.getUsername() != null
                && !verifyRequest.getUsername().isBlank()
                        ? verifyRequest.getUsername()
                        : (verifyRequest != null ? verifyRequest.getEmail() : null);
        if (doctorService.existsByUsernameOrEmail(identifier)) {
            return doctorController.verifyLoginOtp(verifyRequest, httpRequest, httpResponse);
        }
        return userController.verifyLoginOtp(verifyRequest, httpRequest, httpResponse);
    }

    @PostMapping("/doctor/send-register-otp")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> sendDoctorRegisterOtp(
            @RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        boolean delivered = doctorService.sendDoctorRegisterOtp(email);
        String msg = delivered
                ? "Mã OTP 6 số đã được gửi tới email của bạn (hiệu lực 5 phút)."
                : "Đã tạo mã OTP xác thực (SMTP chưa cấu hình trong môi trường hiện tại).";
        return ResponseEntity.ok(new ResponseDTO<>(true, msg, Map.of("emailSent", delivered, "cooldownSeconds", 60)));
    }

    @PostMapping("/doctor/register")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> registerDoctorWithOtp(
            @RequestBody Map<String, String> body) {
        if (body == null) {
            throw new IllegalArgumentException("Thiếu thông tin đăng ký bác sĩ.");
        }
        var created = doctorService.registerDoctorWithOtp(
                body.get("email"),
                body.get("fullName"),
                body.get("specialty"),
                body.get("password"),
                body.get("otp"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("doctorId", created.getDoctor_id());
        data.put("username", created.getUsername());
        data.put("email", created.getEmail());
        data.put("specialty", created.getSpecialty());
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đăng ký tài khoản Bác sĩ thành công! Bạn có thể đăng nhập ngay.",
                data));
    }

    @PostMapping("/doctor/send-reset-otp")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> sendDoctorResetOtp(
            @RequestBody Map<String, String> body) {
        String email = body != null ? body.get("email") : null;
        boolean delivered = doctorService.sendDoctorResetOtp(email);
        String msg = delivered
                ? "Mã OTP đặt lại mật khẩu đã được gửi tới email bác sĩ (hiệu lực 5 phút)."
                : "Đã tạo mã OTP đặt lại mật khẩu (SMTP chưa cấu hình trong môi trường hiện tại).";
        return ResponseEntity.ok(new ResponseDTO<>(true, msg, Map.of("emailSent", delivered, "cooldownSeconds", 60)));
    }

    @PostMapping("/doctor/reset-password")
    public ResponseEntity<ResponseDTO<Void>> resetDoctorPasswordWithOtp(
            @RequestBody Map<String, String> body) {
        if (body == null) {
            throw new IllegalArgumentException("Thiếu thông tin đặt lại mật khẩu.");
        }
        doctorService.resetDoctorPasswordWithOtp(
                body.get("email"),
                body.get("otp"),
                body.get("newPassword"));
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đặt lại mật khẩu thành công! Vui lòng đăng nhập bằng mật khẩu mới.",
                null));
    }
}
