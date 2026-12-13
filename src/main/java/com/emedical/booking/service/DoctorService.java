package com.emedical.booking.service;

import java.util.List;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.emedical.booking.dto.DoctorDTO.RegisterDoctorRequest;
import com.emedical.booking.dto.DoctorDTO.logoutDoctorResquest;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.dto.UserDTO.VerifyOtpRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.repository.DoctorRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class DoctorService {

    public static final List<String> ALLOWED_SPECIALTIES = List.of("Nội tổng quát", "Nhi");
    private static final String DEFAULT_SPECIALTY = "Nội tổng quát";
    private static final String DEFAULT_ROOM = "Phòng 201 - Tầng 2";

    private final DoctorRepository doctorRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final DoctorSlotsService doctorSlotsService;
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

    public boolean verifyOtp(VerifyOtpRequest request) {
        String id = request.getUsername() != null && !request.getUsername().isBlank()
                ? request.getUsername()
                : request.getEmail();
        verifyLoginOtp(id, request.getOtp());
        return true;
    }

    public Doctor login(LoginRequest loginRequest) {
        Doctor doctor = authenticateCredentials(loginRequest);
        log.info("Bác sĩ đăng nhập thành công: {}", doctor.getUsername());
        return doctor;
    }

    public void logout(String username) {
        log.info("Đang xử lí đăng xuất tài khoản bác sĩ: {}", username);
        doctorRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản"));
    }

    public void logout(logoutDoctorResquest logoutDoctorResquest) {
        if (logoutDoctorResquest != null) {
            logout(logoutDoctorResquest.getUsername());
        }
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
        if (specialty == null || specialty.isBlank()) {
            return false;
        }
        String normalized = specialty.trim().toLowerCase().replaceAll("\\s+", " ");
        return "nội tổng quát".equals(normalized) || "nhi".equals(normalized);
    }

    public List<DoctorSlot> getDoctorSlots(String username) {
        return doctorSlotsService.getSlotsByDoctorUsername(username);
    }

    public List<DoctorSlot> ReadingDoctoSlots(String username) {
        return getDoctorSlots(username);
    }

    public List<Appoinment> getDoctorAppointments(Long doctorId) {
        return appoinmentService.getAppointmentsByDoctor(doctorId);
    }

    public List<Appoinment> ReadingAppoinmentsUser(Long doctorId) {
        return getDoctorAppointments(doctorId);
    }

    public List<Appoinment> rejectAppointment(Long doctorId, Long appointmentId) {
        return appoinmentService.rejectAndReassignAppointment(doctorId, appointmentId);
    }

    public List<Appoinment> RejectAppointment(Long doctorId, Long appoinmentId) {
        return rejectAppointment(doctorId, appoinmentId);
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
        if (raw == null || raw.isBlank()) {
            return DEFAULT_SPECIALTY;
        }
        String normalized = raw.trim().toLowerCase().replaceAll("\\s+", " ");
        if ("nội tổng quát".equals(normalized) || "khoa nội tổng quát".equals(normalized)) {
            return "Nội tổng quát";
        }
        if ("nhi".equals(normalized) || "nhi khoa".equals(normalized) || "khoa nhi".equals(normalized)) {
            return "Nhi";
        }
        throw new RuntimeException(
                "Chuyên khoa không hợp lệ. Phòng khám Đa khoa An Tâm chỉ tiếp nhận 2 khoa: Nội tổng quát và Nhi");
    }

    private Optional<Doctor> findByUsernameOrEmail(String identifier) {
        return doctorRepository.findByUsername(identifier)
                .or(() -> doctorRepository.findByEmailIgnoreCase(identifier));
    }
}
