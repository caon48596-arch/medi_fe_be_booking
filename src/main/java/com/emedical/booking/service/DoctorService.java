package com.emedical.booking.service;

import java.util.List;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.emedical.booking.dto.DoctorDTO.RegisterDoctorRequest;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.util.ClinicSpecialty;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class DoctorService {

    public static final List<String> ALLOWED_SPECIALTIES = ClinicSpecialty.ALLOWED_SPECIALTIES;
    private static final String DEFAULT_SPECIALTY = ClinicSpecialty.INTERNAL;
    private static final String DEFAULT_ROOM = "Phòng 201 - Tầng 2";

    private final DoctorRepository doctorRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final AppoinmentService appoinmentService;

    public Doctor register(RegisterDoctorRequest registerDoctorRequest) {
        if (registerDoctorRequest.getUsername() == null || registerDoctorRequest.getUsername().isBlank()) {
            throw new RuntimeException("Tên đăng nhập không được để trống");
        }

        String username = registerDoctorRequest.getUsername().trim();
        log.info("Đang xử lí tạo tài khoản cho bác sĩ mới: {}", username);

        if (doctorRepository.existsByUsername(username)) {
            log.warn("Username bác sĩ {} đã tồn tại", username);
            throw new RuntimeException("Tài khoản bác sĩ " + username + " đã được sử dụng.");
        }

        String confirmPassword = registerDoctorRequest.getEffectiveConfirmPassword();
        if (registerDoctorRequest.getPassword() == null || !registerDoctorRequest.getPassword().equals(confirmPassword)) {
            throw new RuntimeException("Mật khẩu xác nhận không khớp");
        }

        if (registerDoctorRequest.getEmail() == null || registerDoctorRequest.getEmail().isBlank()) {
            throw new RuntimeException("Email không được để trống");
        }

        String specialty = (registerDoctorRequest.getSpecialty() != null && !registerDoctorRequest.getSpecialty().isBlank())
                ? normalizeAndValidateSpecialty(registerDoctorRequest.getSpecialty())
                : DEFAULT_SPECIALTY;

        String room = (registerDoctorRequest.getRoom_number() != null && !registerDoctorRequest.getRoom_number().isBlank())
                ? registerDoctorRequest.getRoom_number().trim()
                : DEFAULT_ROOM;

        Integer price = (registerDoctorRequest.getPrice() != null && registerDoctorRequest.getPrice() > 0)
                ? registerDoctorRequest.getPrice()
                : null;

        Doctor doctor = Doctor.builder()
                .username(username)
                .password(passwordEncoder.encode(registerDoctorRequest.getPassword()))
                .email(registerDoctorRequest.getEmail().trim())
                .specialty(specialty)
                .room_number(room)
                .price(price)
                .active(true)
                .build();

        Doctor savedDoctor = doctorRepository.save(doctor);
        log.info("Đăng ký thành công tài khoản Bác sĩ ID #{}: {}", savedDoctor.getDoctor_id(), savedDoctor.getUsername());
        return savedDoctor;
    }

    public Doctor validateCredentialsAndCreateOtp(LoginRequest loginRequest) {
        return validateCredentialsAndCreateOtp(loginRequest, null);
    }

    public Doctor validateCredentialsAndCreateOtp(LoginRequest loginRequest, String clientIp) {
        Doctor doctor = authenticateCredentials(loginRequest);
        otpService.issueLoginOtp(OtpService.DOCTOR_SCOPE, doctor.getUsername(), doctor.getEmail(), "Bác sĩ", clientIp);
        return doctor;
    }

    public Integer getLoginOtp(String usernameOrEmail) {
        return otpService.getLoginOtp(OtpService.DOCTOR_SCOPE, usernameOrEmail);
    }

    public Doctor verifyLoginOtp(String usernameOrEmail, Integer otp) {
        if (usernameOrEmail == null || usernameOrEmail.isBlank()) {
            throw new RuntimeException("Tên đăng nhập hoặc email không được để trống");
        }
        String identifier = usernameOrEmail.trim();
        Optional<Doctor> docOpt = findByUsernameOrEmail(identifier);
        String fallbackIdentifier = docOpt
                .map(d -> identifier.equalsIgnoreCase(d.getUsername()) ? d.getEmail() : d.getUsername())
                .orElse(null);

        otpService.verifyAndConsumeOtp(OtpService.DOCTOR_SCOPE, identifier, fallbackIdentifier, otp);

        Doctor doctor = docOpt.orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin tài khoản bác sĩ"));
        otpService.clearOtp(OtpService.DOCTOR_SCOPE, doctor.getUsername(), doctor.getEmail());
        log.info("Xác thực OTP đăng nhập thành công cho bác sĩ: {}", doctor.getUsername());
        return doctor;
    }

    public void logout(String username) {
        log.info("Đang xử lí đăng xuất tài khoản bác sĩ: {}", username);
        doctorRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản"));
    }

    public Doctor getByUsername(String username) {
        return doctorRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + username));
    }

    public List<Doctor> getAllDoctors() {
        log.info("Đang lấy danh sách toàn bộ bác sĩ nội bộ bệnh viện");
        return doctorRepository.findAll();
    }

    public List<Doctor> getPublicActiveDoctors() {
        return doctorRepository.findAll().stream()
                .filter(Doctor::isActive)
                .filter(d -> isAllowedSpecialty(d.getSpecialty()))
                .toList();
    }

    public static boolean isAllowedSpecialty(String specialty) {
        return ClinicSpecialty.isAllowed(specialty);
    }

    private Doctor authenticateCredentials(LoginRequest loginRequest) {
        if (loginRequest.getUsername() == null || loginRequest.getUsername().isBlank()) {
            throw new RuntimeException("Tên đăng nhập không được để trống");
        }

        String identifier = loginRequest.getUsername().trim();
        log.info("Đang kiểm tra thông tin đăng nhập cho bác sĩ: {}", identifier);

        Doctor doctor = findByUsernameOrEmail(identifier)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + identifier));

        if (!passwordEncoder.matches(loginRequest.getPassword(), doctor.getPassword())) {
            throw new RuntimeException("Mật khẩu không chính xác");
        }

        if (!doctor.isActive()) {
            throw new RuntimeException("Tài khoản bác sĩ hiện đang bị vô hiệu hóa");
        }

        return doctor;
    }

    public boolean existsByUsernameOrEmail(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return false;
        }
        return findByUsernameOrEmail(identifier.trim()).isPresent();
    }

    public Doctor updateDoctor(Long doctorId, RegisterDoctorRequest request, Boolean active) {
        Doctor doctor = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bác sĩ ID: " + doctorId));

        if (request != null) {
            if (request.getEmail() != null && !request.getEmail().isBlank()) {
                doctor.setEmail(request.getEmail().trim());
            }
            if (request.getSpecialty() != null && !request.getSpecialty().isBlank()) {
                doctor.setSpecialty(normalizeAndValidateSpecialty(request.getSpecialty()));
            }
            if (request.getRoom_number() != null) {
                doctor.setRoom_number(request.getRoom_number().trim());
            }
            if (request.getPrice() != null) {
                doctor.setPrice(request.getPrice());
            }
            if (request.getPassword() != null && !request.getPassword().isBlank()) {
                doctor.setPassword(passwordEncoder.encode(request.getPassword()));
            }
        }
        if (active != null) {
            doctor.setActive(active);
        }
        return doctorRepository.save(doctor);
    }

    public Doctor toggleDoctorActive(Long doctorId) {
        Doctor doctor = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bác sĩ ID: " + doctorId));
        doctor.setActive(!doctor.isActive());
        return doctorRepository.save(doctor);
    }

    public void deleteDoctor(Long doctorId) {
        Doctor doctor = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bác sĩ ID: " + doctorId));
        List<Appoinment> apps = appoinmentService.getAppointmentsByDoctor(doctorId);
        if (!apps.isEmpty()) {
            throw new RuntimeException("Bác sĩ đã có lịch hẹn trong hệ thống. Vui lòng khóa tài khoản thay vì xóa.");
        }
        doctorRepository.delete(doctor);
    }

    public String normalizeAndValidateSpecialty(String raw) {
        return ClinicSpecialty.normalizeAndValidate(raw);
    }

    public boolean sendDoctorRegisterOtp(String email) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ email bác sĩ hợp lệ.");
        }
        if (doctorRepository.findByEmailIgnoreCase(cleanEmail).isPresent()) {
            throw new IllegalArgumentException("Email này đã được đăng ký cho tài khoản bác sĩ khác.");
        }
        return otpService.issueDoctorActionOtp(
                "register",
                cleanEmail,
                "Mã OTP đăng ký tài khoản Bác sĩ",
                "xác thực đăng ký tài khoản Bác sĩ");
    }

    public Doctor registerDoctorWithOtp(
            String email,
            String fullName,
            String specialty,
            String password,
            String otp) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ email hợp lệ.");
        }
        if (doctorRepository.findByEmailIgnoreCase(cleanEmail).isPresent()) {
            throw new IllegalArgumentException("Email này đã được đăng ký cho tài khoản bác sĩ khác.");
        }
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException("Mật khẩu phải có ít nhất 6 ký tự.");
        }

        String normalizedSpecialty = (specialty != null && !specialty.isBlank())
                ? normalizeAndValidateSpecialty(specialty)
                : null;

        otpService.verifyAndConsumeDoctorActionOtp("register", cleanEmail, otp);

        String baseUsername = deriveDoctorUsername(fullName, cleanEmail);
        String uniqueUsername = baseUsername;
        int suffix = 1;
        while (doctorRepository.existsByUsername(uniqueUsername)) {
            uniqueUsername = baseUsername + "_" + suffix++;
        }

        Doctor doctor = Doctor.builder()
                .username(uniqueUsername)
                .email(cleanEmail)
                .password(passwordEncoder.encode(password))
                .specialty(normalizedSpecialty)
                .room_number(DEFAULT_ROOM)
                .price(150000)
                .active(true)
                .book(false)
                .build();
        Doctor saved = doctorRepository.save(doctor);
        log.info("Đăng ký bác sĩ qua OTP Email thành công: {} ({})", saved.getUsername(), saved.getEmail());
        return saved;
    }

    public boolean sendDoctorResetOtp(String email) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ email bác sĩ hợp lệ.");
        }
        doctorRepository.findByEmailIgnoreCase(cleanEmail)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản Bác sĩ khớp với email này."));
        return otpService.issueDoctorActionOtp(
                "reset",
                cleanEmail,
                "Mã OTP đặt lại mật khẩu Bác sĩ",
                "đặt lại mật khẩu tài khoản Bác sĩ");
    }

    public void resetDoctorPasswordWithOtp(String email, String otp, String newPassword) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ email hợp lệ.");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("Mật khẩu mới phải có ít nhất 6 ký tự.");
        }
        Doctor doctor = doctorRepository.findByEmailIgnoreCase(cleanEmail)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản Bác sĩ khớp với email này."));

        otpService.verifyAndConsumeDoctorActionOtp("reset", cleanEmail, otp);
        doctor.setPassword(passwordEncoder.encode(newPassword));
        doctorRepository.save(doctor);
        log.info("Đã đặt lại mật khẩu cho bác sĩ {} qua OTP Email.", doctor.getEmail());
    }

    private String deriveDoctorUsername(String fullName, String email) {
        String source = (fullName != null && !fullName.isBlank())
                ? fullName.trim()
                : email.substring(0, email.indexOf('@'));
        String normalized = java.text.Normalizer.normalize(source, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (normalized.isEmpty()) {
            normalized = "bacsi";
        }
        return normalized.length() > 30 ? normalized.substring(0, 30) : normalized;
    }

    private Optional<Doctor> findByUsernameOrEmail(String identifier) {
        return doctorRepository.findByUsername(identifier)
                .or(() -> doctorRepository.findByEmailIgnoreCase(identifier));
    }
}
