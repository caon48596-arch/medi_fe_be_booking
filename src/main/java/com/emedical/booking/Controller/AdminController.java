package com.emedical.booking.Controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.AppoinmentDTO.AppoinmentRequestDTO;
import com.emedical.booking.dto.DoctorDTO.RegisterDoctorRequest;
import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/admin", "/api/admin"})
@RequiredArgsConstructor
public class AdminController {

    private final DoctorService doctorService;
    private final AppoinmentService appoinmentService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @GetMapping("/doctors")
    public ResponseEntity<ResponseDTO<List<Doctor>>> getAllDoctors() {
        return ResponseEntity.ok(
                new ResponseDTO<>(true, "Lấy danh sách bác sĩ thành công", doctorService.getAllDoctors()));
    }

    @PostMapping("/doctors")
    public ResponseEntity<ResponseDTO<Doctor>> createDoctor(@RequestBody RegisterDoctorRequest request) {
        if ((request.getConfirmPassword() == null || request.getConfirmPassword().isBlank())
                && (request.getConfirePassword() == null || request.getConfirePassword().isBlank())) {
            request.setConfirmPassword(request.getPassword());
        }
        Doctor doctor = doctorService.register(request);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Thêm bác sĩ mới thành công", doctor));
    }

    @PutMapping("/doctors/{id}")
    public ResponseEntity<ResponseDTO<Doctor>> updateDoctor(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        RegisterDoctorRequest request = new RegisterDoctorRequest();
        if (body.get("email") != null) request.setEmail(String.valueOf(body.get("email")));
        if (body.get("specialty") != null) request.setSpecialty(String.valueOf(body.get("specialty")));
        if (body.get("room_number") != null) request.setRoom_number(String.valueOf(body.get("room_number")));
        if (body.get("price") != null && !String.valueOf(body.get("price")).isBlank()) {
            request.setPrice(Integer.valueOf(String.valueOf(body.get("price"))));
        }
        if (body.get("password") != null) request.setPassword(String.valueOf(body.get("password")));
        Boolean active = body.get("active") != null ? Boolean.valueOf(String.valueOf(body.get("active"))) : null;

        Doctor updated = doctorService.updateDoctor(id, request, active);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Cập nhật thông tin bác sĩ thành công", updated));
    }

    @RequestMapping(value = "/doctors/{id}/toggle-active", method = { RequestMethod.PATCH, RequestMethod.POST })
    public ResponseEntity<ResponseDTO<Doctor>> toggleDoctorActive(@PathVariable Long id) {
        Doctor updated = doctorService.toggleDoctorActive(id);
        String msg = updated.isActive() ? "Đã mở khóa tài khoản bác sĩ" : "Đã khóa tài khoản bác sĩ";
        return ResponseEntity.ok(new ResponseDTO<>(true, msg, updated));
    }

    @DeleteMapping("/doctors/{id}")
    public ResponseEntity<ResponseDTO<Void>> deleteDoctor(@PathVariable Long id) {
        doctorService.deleteDoctor(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa bác sĩ thành công", null));
    }

    @GetMapping("/appointments")
    public ResponseEntity<ResponseDTO<List<Appoinment>>> getAllAppointments() {
        List<Appoinment> list = appoinmentService.readAppointments(null);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy toàn bộ lịch hẹn thành công", list));
    }

    @RequestMapping(value = "/appointments/{id}/status", method = { RequestMethod.PATCH, RequestMethod.PUT })
    public ResponseEntity<ResponseDTO<Appoinment>> updateAppointmentStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String status = body != null ? body.get("status") : null;
        if (status == null || status.isBlank()) {
            throw new RuntimeException("Vui lòng cung cấp trạng thái mới");
        }
        AppoinmentRequestDTO dto = new AppoinmentRequestDTO();
        dto.setAppoinmentId(id);
        dto.setStatus(status.trim().toUpperCase());
        Appoinment updated = appoinmentService.updateAppoinment(dto);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Cập nhật trạng thái lịch hẹn thành công", updated));
    }

    @PostMapping("/appointments/{id}/cancel")
    public ResponseEntity<ResponseDTO<Appoinment>> cancelAppointment(@PathVariable Long id) {
        Appoinment cancelled = appoinmentService.cancelAppointment(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã hủy lịch hẹn thành công", cancelled));
    }

    // ==================== QUẢN LÝ NHÂN VIÊN QUẦY (ROLE_STAFF) ====================
    @GetMapping("/staff")
    public ResponseEntity<ResponseDTO<List<User>>> getAllStaff() {
        List<User> staffList = userRepository.findAll().stream()
                .filter(u -> "ROLE_STAFF".equalsIgnoreCase(u.getRole()))
                .toList();
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy danh sách nhân viên quầy thành công", staffList));
    }

    @PostMapping("/staff")
    public ResponseEntity<ResponseDTO<User>> createStaff(@RequestBody Map<String, String> body) {
        if (body == null) {
            throw new IllegalArgumentException("Thiếu thông tin nhân viên.");
        }
        String username = body.get("username") != null ? body.get("username").trim() : "";
        String email = body.get("email") != null ? body.get("email").trim().toLowerCase() : null;
        String password = body.get("password") != null ? body.get("password") : "";
        String fullName = body.get("fullName") != null ? body.get("fullName").trim() : username;
        String phone = body.get("phone") != null ? body.get("phone").trim() : null;

        if (username.isEmpty() || password.length() < 6) {
            throw new IllegalArgumentException("Vui lòng nhập tên đăng nhập và mật khẩu tối thiểu 6 ký tự.");
        }
        if (userRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("Tên đăng nhập đã tồn tại.");
        }
        if (email != null && !email.isBlank() && userRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new IllegalArgumentException("Email đã được sử dụng.");
        }

        User staff = User.builder()
                .username(username)
                .email((email != null && !email.isBlank()) ? email : null)
                .password(passwordEncoder.encode(password))
                .full_name(fullName)
                .phone(phone)
                .role("ROLE_STAFF")
                .active(true)
                .build();
        return ResponseEntity.ok(new ResponseDTO<>(true, "Tạo tài khoản nhân viên quầy thành công", userRepository.save(staff)));
    }

    @RequestMapping(value = "/staff/{id}/toggle-active", method = { RequestMethod.PATCH, RequestMethod.POST })
    public ResponseEntity<ResponseDTO<User>> toggleStaffActive(@PathVariable Long id) {
        User staff = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy nhân viên ID: " + id));
        if (!"ROLE_STAFF".equalsIgnoreCase(staff.getRole())) {
            throw new IllegalArgumentException("Tài khoản này không phải nhân viên quầy.");
        }
        staff.setActive(!staff.isActive());
        User saved = userRepository.save(staff);
        String msg = saved.isActive() ? "Đã mở khóa tài khoản nhân viên" : "Đã khóa tài khoản nhân viên";
        return ResponseEntity.ok(new ResponseDTO<>(true, msg, saved));
    }
}
