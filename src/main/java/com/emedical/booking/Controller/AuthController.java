package com.emedical.booking.Controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.dto.UserDTO.LoginResponse;
import com.emedical.booking.dto.UserDTO.VerifyOtpRequest;
import com.emedical.booking.service.DoctorService;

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

    @PostMapping("/login")
    public ResponseEntity<ResponseDTO<LoginResponse>> login(
            @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String identifier = request != null ? request.getUsername() : null;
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
