package com.emedical.booking.Controller;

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
            if (matchedUser != null && "ROLE_ADMIN".equalsIgnoreCase(matchedUser.getRole())) {
                return userController.loginUser(request, httpRequest, httpResponse);
            }
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                    new ResponseDTO<>(false, "Tài khoản này không có quyền Bác sĩ/Quản trị", null));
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
}
