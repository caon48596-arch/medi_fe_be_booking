package com.emedical.booking.Controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.dto.UserDTO.CreateUserResponse;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.dto.UserDTO.LoginResponse;
import com.emedical.booking.dto.UserDTO.LogoutRequest;
import com.emedical.booking.dto.UserDTO.LogoutResponse;
import com.emedical.booking.dto.UserDTO.RegisterRequest;
import com.emedical.booking.dto.UserDTO.UpdateUserRequest;
import com.emedical.booking.dto.UserDTO.VerifyOtpRequest;
import com.emedical.booking.dto.UserDTO.deleteUserResponse;
import com.emedical.booking.dto.UserDTO.updateUserResponse;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.User;
import com.emedical.booking.security.CustomUserDetailsService;
import com.emedical.booking.security.SessionAuthenticationService;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.EmailService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping({"/user", "/api/user"})
public class UserController {

    private final UserService userService;
    private final AppoinmentService appoinmentService;
    private final OtpService otpService;
    private final EmailService emailService;
    private final CustomUserDetailsService customUserDetailsService;
    private final SessionAuthenticationService sessionAuthenticationService;

    @PostMapping("/register")
    public ResponseEntity<ResponseDTO<CreateUserResponse>> createUser(@RequestBody RegisterRequest registerRequest) {
        User user = userService.register(registerRequest);
        CreateUserResponse createUserResponse = new CreateUserResponse(
                user.getUser_id(),
                user.getUsername(),
                user.getEmail(),
                null);

        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đăng ký tài khoản bệnh nhân thành công! Vui lòng tiến hành đăng nhập.",
                createUserResponse));
    }

    @PostMapping("/login")
    public ResponseEntity<ResponseDTO<LoginResponse>> loginUser(
            @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response) {

        if (loginRequest.getOtp() == null) {
            User checkedUser = userService.authenticateWithoutOtp(loginRequest);
            if (checkedUser.getEmail() == null || checkedUser.getEmail().isBlank()) {
                UserDetails userDetails = customUserDetailsService.loadUserOnlyByUsername(checkedUser.getUsername());
                List<String> roles = sessionAuthenticationService.establishSession(userDetails, request, response);
                LoginResponse directResponse = new LoginResponse(checkedUser.getUsername(), roles);
                return ResponseEntity.ok(new ResponseDTO<>(true, "Đăng nhập thành công!", directResponse));
            }

            User user = userService.validateCredentialsAndCreateOtp(loginRequest, OtpService.extractClientIp(request));
            Integer otp = userService.getLoginOtp(user.getUsername());
            boolean mailSent = otpService.isOtpEmailDelivered(OtpService.USER_SCOPE, user.getUsername());

            String maskedEmail = otpService.maskEmail(user.getEmail());
            String message = otpService.buildOtpPendingMessage(
                    "Thông tin đăng nhập chính xác!",
                    maskedEmail,
                    otp,
                    mailSent,
                    emailService.isMailConfigured());

            LoginResponse pendingResponse = new LoginResponse(user.getUsername(), true, maskedEmail, null);
            return ResponseEntity.ok(new ResponseDTO<>(true, message, pendingResponse));
        }

        User user = userService.verifyLoginOtp(loginRequest.getUsername(), loginRequest.getOtp());
        UserDetails userDetails = customUserDetailsService.loadUserOnlyByUsername(user.getUsername());
        List<String> roles = sessionAuthenticationService.establishSession(userDetails, request, response);

        LoginResponse loginResponse = new LoginResponse(user.getUsername(), roles);
        return ResponseEntity.ok(
                new ResponseDTO<>(true, "Xác nhận OTP thành công! Đăng nhập thành công.", loginResponse));
    }

    @PostMapping("/verify-login-otp")
    public ResponseEntity<ResponseDTO<LoginResponse>> verifyLoginOtp(
            @RequestBody VerifyOtpRequest verifyRequest,
            HttpServletRequest request,
            HttpServletResponse response) {
        LoginRequest loginRequest = new LoginRequest();
        String identifier = verifyRequest.getUsername() != null && !verifyRequest.getUsername().isBlank()
                ? verifyRequest.getUsername()
                : verifyRequest.getEmail();
        loginRequest.setUsername(identifier);
        loginRequest.setOtp(verifyRequest.getOtp());
        return loginUser(loginRequest, request, response);
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<ResponseDTO<String>> verifyOtp(@RequestBody VerifyOtpRequest verifyOtpRequest) {
        userService.verifyOtp(verifyOtpRequest);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Xác thực OTP thành công", "SUCCESS"));
    }

    @PostMapping("/logout")
    public ResponseEntity<ResponseDTO<LogoutResponse>> logoutUser(
            @RequestBody(required = false) LogoutRequest logoutRequest,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (logoutRequest != null && logoutRequest.getUsername() != null) {
            userService.logout(logoutRequest.getUsername());
        }
        sessionAuthenticationService.clearSession(request, response);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đăng xuất thành công", null));
    }

    @GetMapping("/get")
    public ResponseEntity<ResponseDTO<List<Appoinment>>> getAppoinmentUser(
            @RequestParam(required = false) Long id,
            @RequestParam(required = false) String username,
            Authentication authentication) {
        requireAuthenticated(authentication);
        String currentUsername;
        Long targetId = id;
        if (isAdmin(authentication)) {
            currentUsername = (username != null) ? username : authentication.getName();
        } else {
            User currentUser = userService.getByUsername(authentication.getName());
            if (username != null && !username.isBlank() && !username.equalsIgnoreCase(currentUser.getUsername())) {
                throw new AccessDeniedException("Bạn không có quyền xem lịch hẹn của người dùng khác");
            }
            if (id != null && !id.equals(currentUser.getUser_id())) {
                throw new AccessDeniedException("Bạn không có quyền xem lịch hẹn của người dùng khác");
            }
            currentUsername = currentUser.getUsername();
            targetId = currentUser.getUser_id();
        }
        List<Appoinment> appoinments = appoinmentService.getAppointmentsForUser(currentUsername, targetId);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy danh sách lịch hẹn thành công", appoinments));
    }

    @PostMapping("/booking")
    public ResponseEntity<ResponseDTO<Appoinment>> bookingUser(
            @RequestBody BookingRequest bookingRequest,
            Authentication authentication) {
        requireAuthenticated(authentication);
        if (!isAdmin(authentication)) {
            if (bookingRequest.getUsername() != null && !bookingRequest.getUsername().isBlank()
                    && !bookingRequest.getUsername().trim().equalsIgnoreCase(authentication.getName())) {
                throw new AccessDeniedException("Bạn không thể đặt lịch thay cho người dùng khác");
            }
            bookingRequest.setUsername(authentication.getName());
        }
        Appoinment appoinment = appoinmentService.bookAppointment(bookingRequest);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đặt lịch khám thành công", appoinment));
    }

    @GetMapping("/profile")
    public ResponseEntity<ResponseDTO<User>> getUserProfile(
            @RequestParam(required = false) String username,
            Authentication authentication) {
        requireAuthenticated(authentication);
        String targetUsername;
        if (isAdmin(authentication)) {
            targetUsername = (username != null && !username.isBlank()) ? username : authentication.getName();
        } else {
            if (username != null && !username.isBlank() && !username.equalsIgnoreCase(authentication.getName())) {
                throw new AccessDeniedException("Bạn không có quyền xem hồ sơ của người dùng khác");
            }
            targetUsername = authentication.getName();
        }
        User user = userService.getByUsername(targetUsername);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy thông tin bệnh nhân thành công", user));
    }

    @GetMapping("/all")
    public ResponseEntity<ResponseDTO<List<User>>> getAllUsers(Authentication authentication) {
        requireAdmin(authentication);
        List<User> users = userService.getAllUsers();
        return ResponseEntity.ok(new ResponseDTO<>(true, "Get all users success", users));
    }

    @GetMapping("/getuser/{id}")
    public ResponseEntity<ResponseDTO<User>> getUser(
            @PathVariable("id") Long id,
            Authentication authentication) {
        verifyUserOwnershipOrAdmin(id, authentication);
        User user = userService.get(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "get user id is success", user));
    }

    @RequestMapping(value = "/updateUser/{id}", method = { RequestMethod.POST, RequestMethod.PUT })
    public ResponseEntity<ResponseDTO<updateUserResponse>> updateUser(
            @PathVariable("id") Long id,
            @RequestBody UpdateUserRequest updateUserRequest,
            Authentication authentication) {
        verifyUserOwnershipOrAdmin(id, authentication);
        updateUserRequest.setUserId(id);
        User user = userService.updateUser(updateUserRequest);
        return ResponseEntity.ok(
                new ResponseDTO<>(true, "update user is success", new updateUserResponse(user.getUser_id())));
    }

    @RequestMapping(value = "/deleteUser/{id}", method = { RequestMethod.POST, RequestMethod.DELETE })
    public ResponseEntity<ResponseDTO<deleteUserResponse>> deleteUser(
            @PathVariable("id") Long id,
            Authentication authentication) {
        requireAdmin(authentication);
        User user = userService.deleteUser(id);
        return ResponseEntity.ok(
                new ResponseDTO<>(true, "delete user is success", new deleteUserResponse(user.getUser_id())));
    }

    private void requireAuthenticated(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để tiếp tục");
        }
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private void requireAdmin(Authentication authentication) {
        requireAuthenticated(authentication);
        if (!isAdmin(authentication)) {
            throw new AccessDeniedException("Chỉ quản trị viên mới có quyền thực hiện thao tác này");
        }
    }

    private void verifyUserOwnershipOrAdmin(Long targetUserId, Authentication authentication) {
        requireAuthenticated(authentication);
        if (isAdmin(authentication)) {
            return;
        }
        User currentUser = userService.getByUsername(authentication.getName());
        if (!currentUser.getUser_id().equals(targetUserId)) {
            throw new AccessDeniedException("Bạn không có quyền truy cập hoặc chỉnh sửa tài khoản khác");
        }
    }
}
