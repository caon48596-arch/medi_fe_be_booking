package com.emedical.booking.service;

import java.util.List;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.dto.UserDTO.GetAppointmentResponse;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.dto.UserDTO.LogoutRequest;
import com.emedical.booking.dto.UserDTO.RegisterRequest;
import com.emedical.booking.dto.UserDTO.UpdateUserRequest;
import com.emedical.booking.dto.UserDTO.VerifyOtpRequest;
import com.emedical.booking.dto.UserDTO.deleteUserRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.UserRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final AppoinmentService appoinmentService;

    private static final String VN_PHONE_REGEX = "^0[35789]\\d{8}$";
    private static final String EMAIL_REGEX = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$";

    public User register(RegisterRequest registerRequest) {
        if (registerRequest.getUsername() == null || registerRequest.getUsername().isBlank()) {
            throw new RuntimeException("Tên đăng nhập không được để trống");
        }

        String username = registerRequest.getUsername().trim();
        log.info("Đang xử lí tạo tài khoản bệnh nhân mới: {}", username);

        if (userRepository.existsByUsername(username)) {
            log.warn("Username {} đã tồn tại", username);
            throw new RuntimeException("Tài khoản " + username + " đã được sử dụng.");
        }

        if (registerRequest.getPassword() == null || registerRequest.getPassword().isBlank()) {
            throw new RuntimeException("Mật khẩu không được để trống");
        }

        String confirmPassword = registerRequest.getEffectiveConfirmPassword();
        if (confirmPassword != null && !confirmPassword.isBlank()
                && !registerRequest.getPassword().equals(confirmPassword)) {
            throw new RuntimeException("Mật khẩu xác nhận không khớp");
        }

        String phone = parsePhoneDigits(registerRequest.getPhone());
        if (phone == null || !phone.matches(VN_PHONE_REGEX)) {
            throw new RuntimeException("Số điện thoại không hợp lệ (cần đúng 10 số Việt Nam, bắt đầu bằng 03/05/07/08/09)");
        }
        if (userRepository.existsByPhone(phone)) {
            throw new RuntimeException("Số điện thoại đã được sử dụng");
        }

        String rawEmail = registerRequest.getEmail();
        String email = (rawEmail != null && !rawEmail.isBlank()) ? rawEmail.trim() : null;
        if (email != null) {
            if (!email.matches(EMAIL_REGEX)) {
                throw new RuntimeException("Định dạng email không hợp lệ");
            }
            if (userRepository.existsByEmailIgnoreCase(email)) {
                throw new RuntimeException("Email đã được sử dụng");
            }
        }

        String fullName = (registerRequest.getFullName() != null && !registerRequest.getFullName().isBlank())
                ? registerRequest.getFullName().trim()
                : username;

        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(registerRequest.getPassword()))
                .email(email)
                .full_name(fullName)
                .phone(phone)
                .address(registerRequest.getAddress())
                .role("ROLE_USER")
                .active(true)
                .build();

        User savedUser = userRepository.save(user);
        log.info("Đăng ký thành công tài khoản bệnh nhân ID #{}: {}", savedUser.getUser_id(), savedUser.getUsername());
        return savedUser;
    }

    public User authenticateWithoutOtp(LoginRequest loginRequest) {
        return authenticateCredentials(loginRequest);
    }

    public Optional<User> findByLoginIdentifier(String identifier) {
        return findByUsernameOrEmail(identifier);
    }

    public User validateCredentialsAndCreateOtp(LoginRequest loginRequest) {
        return validateCredentialsAndCreateOtp(loginRequest, null);
    }

    public User validateCredentialsAndCreateOtp(LoginRequest loginRequest, String clientIp) {
        User user = authenticateCredentials(loginRequest);
        otpService.issueLoginOtp(OtpService.USER_SCOPE, user.getUsername(), user.getEmail(), "Bệnh nhân", clientIp);
        return user;
    }

    public Integer getLoginOtp(String usernameOrEmail) {
        return otpService.getLoginOtp(OtpService.USER_SCOPE, usernameOrEmail);
    }

    public User verifyLoginOtp(String usernameOrEmail, Integer otp) {
        if (usernameOrEmail == null || usernameOrEmail.isBlank()) {
            throw new RuntimeException("Tên đăng nhập hoặc email không được để trống");
        }
        String identifier = usernameOrEmail.trim();
        Optional<User> userOpt = findByUsernameOrEmail(identifier);
        String fallbackIdentifier = userOpt
                .map(u -> identifier.equalsIgnoreCase(u.getUsername()) ? u.getEmail() : u.getUsername())
                .orElse(null);

        otpService.verifyAndConsumeOtp(OtpService.USER_SCOPE, identifier, fallbackIdentifier, otp);

        User user = userOpt.orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin tài khoản"));
        otpService.clearOtp(OtpService.USER_SCOPE, user.getUsername(), user.getEmail());
        log.info("Xác thực OTP đăng nhập thành công cho bệnh nhân: {}", user.getUsername());
        return user;
    }

    public boolean verifyOtp(VerifyOtpRequest request) {
        String id = request.getUsername() != null && !request.getUsername().isBlank()
                ? request.getUsername()
                : request.getEmail();
        verifyLoginOtp(id, request.getOtp());
        return true;
    }

    public User login(LoginRequest loginRequest) {
        User user = authenticateCredentials(loginRequest);
        log.info("Đăng nhập thành công: {}", user.getUsername());
        return user;
    }

    public User logout(String username) {
        log.info("Đang xử lí đăng xuất tài khoản: {}", username);
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản"));
    }

    public User logout(LogoutRequest logoutRequest) {
        return logout(logoutRequest != null ? logoutRequest.getUsername() : null);
    }

    public List<Appoinment> getAppoinments(GetAppointmentResponse request) {
        return appoinmentService.getAppointmentsForUser(
                request != null ? request.getUsername() : null,
                request != null ? request.getId() : null);
    }

    public Appoinment booking(BookingRequest bookingRequest) {
        return appoinmentService.bookAppointment(bookingRequest);
    }

    public User getByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found: " + username));
    }

    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    public User get(Long id) {
        log.info("Searching user with id: {}", id);
        return userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("User id does not exist"));
    }

    public User updateUser(UpdateUserRequest updateUserRequest) {
        User user = userRepository.findById(updateUserRequest.getUserId())
                .orElseThrow(() -> new RuntimeException("User id does not exist"));

        if (updateUserRequest.getUsername() != null) {
            user.setUsername(updateUserRequest.getUsername());
        }
        if (updateUserRequest.getEmail() != null) {
            user.setEmail(updateUserRequest.getEmail());
        }
        if (updateUserRequest.getAddress() != null) {
            user.setAddress(updateUserRequest.getAddress());
        }
        if (updateUserRequest.getPhone() != null) {
            user.setPhone(parsePhoneDigits(updateUserRequest.getPhone()));
        } else if (updateUserRequest.getPhoneNumber() != null) {
            String parsed = parsePhoneDigits(updateUserRequest.getPhoneNumber());
            if (parsed != null) {
                user.setPhone(parsed);
            }
        }

        return userRepository.save(user);
    }

    public User deleteUser(Long userId) {
        log.info("Deleting user with id: {}", userId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User does not exist"));
        userRepository.delete(user);
        return user;
    }

    public User deleteUser(deleteUserRequest deleteUserRequest) {
        return deleteUser(deleteUserRequest != null ? deleteUserRequest.getId() : null);
    }

    private User authenticateCredentials(LoginRequest loginRequest) {
        if (loginRequest.getUsername() == null || loginRequest.getUsername().isBlank()) {
            throw new RuntimeException("Tên đăng nhập không được để trống");
        }

        String identifier = loginRequest.getUsername().trim();
        log.info("Đang kiểm tra thông tin đăng nhập cho bệnh nhân: {}", identifier);

        User user = findByUsernameOrEmail(identifier)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản: " + identifier));

        if (!passwordEncoder.matches(loginRequest.getPassword(), user.getPassword())) {
            throw new RuntimeException("Mật khẩu không chính xác");
        }

        if (!user.isActive()) {
            throw new RuntimeException("Tài khoản hiện đang bị vô hiệu hóa");
        }

        return user;
    }

    private Optional<User> findByUsernameOrEmail(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return Optional.empty();
        }
        String trimmed = identifier.trim();
        Optional<User> byUsername = userRepository.findByUsername(trimmed);
        if (byUsername.isPresent()) {
            return byUsername;
        }
        Optional<User> byEmail = userRepository.findByEmailIgnoreCase(trimmed);
        if (byEmail.isPresent()) {
            return byEmail;
        }
        String digits = parsePhoneDigits(trimmed);
        if (digits != null && digits.matches(VN_PHONE_REGEX)) {
            return userRepository.findByPhone(digits);
        }
        return Optional.empty();
    }

    private String parsePhoneDigits(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String digits = rawPhone.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? null : digits;
    }
}
