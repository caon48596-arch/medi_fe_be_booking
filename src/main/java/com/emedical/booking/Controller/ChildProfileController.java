package com.emedical.booking.Controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.ChildProfile;
import com.emedical.booking.entity.ChildVaccination;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.ChildProfileService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/children", "/api/children"})
@RequiredArgsConstructor
public class ChildProfileController {

    private final ChildProfileService childProfileService;
    private final AppoinmentService appoinmentService;

    @GetMapping
    public ResponseEntity<ResponseDTO<List<ChildProfile>>> listMyChildren(Authentication authentication) {
        requireAuthenticated(authentication);
        if (hasRole(authentication, "ROLE_DOCTOR") && !isAdmin(authentication)) {
            List<ChildProfile> children = childProfileService.listChildrenForDoctor(authentication.getName());
            return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy danh sách hồ sơ bé có lịch hẹn thành công", children));
        }
        List<ChildProfile> children = childProfileService.listMyChildren(authentication.getName());
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy danh sách hồ sơ bé thành công", children));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO<ChildProfile>> getChild(
            @PathVariable Long id,
            Authentication authentication) {
        requireAuthenticated(authentication);
        if (hasRole(authentication, "ROLE_DOCTOR") && !isAdmin(authentication)) {
            ChildProfile child = childProfileService.getChildForDoctor(id, authentication.getName());
            return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy hồ sơ bé thành công", child));
        }
        ChildProfile child = childProfileService.getChild(id, authentication.getName(), isAdmin(authentication));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy hồ sơ bé thành công", child));
    }

    @PostMapping
    public ResponseEntity<ResponseDTO<ChildProfile>> createChild(
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        requireAuthenticated(authentication);
        rejectDoctorWrite(authentication);
        ChildProfile created = childProfileService.createChild(
                authentication.getName(),
                asString(body.get("fullName")),
                asLocalDate(body.get("dateOfBirth")),
                asString(body.get("gender")),
                asDouble(body.get("weightKg")),
                asString(body.get("allergies")),
                asString(body.get("vaccinationNote")),
                asString(body.get("notes")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Tạo hồ sơ bé thành công", created));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ResponseDTO<ChildProfile>> updateChild(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        requireAuthenticated(authentication);
        rejectDoctorWrite(authentication);
        boolean weightProvided = body != null && body.containsKey("weightKg");
        ChildProfile updated = childProfileService.updateChild(
                id,
                authentication.getName(),
                isAdmin(authentication),
                asString(body != null ? body.get("fullName") : null),
                asLocalDate(body != null ? body.get("dateOfBirth") : null),
                asString(body != null ? body.get("gender") : null),
                asDouble(body != null ? body.get("weightKg") : null),
                weightProvided,
                asString(body != null ? body.get("allergies") : null),
                asString(body != null ? body.get("vaccinationNote") : null),
                asString(body != null ? body.get("notes") : null));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Cập nhật hồ sơ bé thành công", updated));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO<Void>> deleteChild(
            @PathVariable Long id,
            Authentication authentication) {
        requireAuthenticated(authentication);
        rejectDoctorWrite(authentication);
        childProfileService.deleteChild(id, authentication.getName(), isAdmin(authentication));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa hồ sơ bé thành công", null));
    }

    @PostMapping("/{id}/book")
    public ResponseEntity<ResponseDTO<Appoinment>> bookForChild(
            @PathVariable Long id,
            @RequestBody BookingRequest bookingRequest,
            Authentication authentication) {
        requireAuthenticated(authentication);
        rejectDoctorWrite(authentication);
        if (bookingRequest == null) {
            throw new RuntimeException("Thông tin đặt lịch không hợp lệ");
        }
        bookingRequest.setUsername(authentication.getName());
        bookingRequest.setChildProfileId(id);
        Appoinment appointment = appoinmentService.bookAppointment(bookingRequest);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đặt lịch khám cho bé thành công", appointment));
    }

    @GetMapping("/{id}/vaccinations")
    public ResponseEntity<ResponseDTO<List<ChildVaccination>>> listVaccinations(
            @PathVariable Long id,
            Authentication authentication) {
        requireAuthenticated(authentication);
        List<ChildVaccination> list = childProfileService.listVaccinations(
                id,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy lịch tiêm chủng của bé thành công", list));
    }

    @PostMapping("/{id}/vaccinations")
    public ResponseEntity<ResponseDTO<ChildVaccination>> createVaccination(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        requireAuthenticated(authentication);
        ChildVaccination created = childProfileService.createVaccination(
                id,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"),
                asString(body != null ? body.get("vaccineName") : null),
                asString(body != null ? body.get("doseNumber") : null),
                asFlexibleLocalDate(body != null ? body.get("scheduledDate") : null, "Ngày dự kiến"),
                asFlexibleLocalDate(body != null ? body.get("administeredDate") : null, "Ngày tiêm"),
                asString(body != null ? body.get("status") : null),
                asString(body != null ? body.get("notes") : null));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã thêm mũi tiêm vào lịch tiêm chủng", created));
    }

    @PutMapping("/{id}/vaccinations/{vacId}")
    public ResponseEntity<ResponseDTO<ChildVaccination>> updateVaccination(
            @PathVariable Long id,
            @PathVariable Long vacId,
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        requireAuthenticated(authentication);
        boolean scheduledProvided = body != null && body.containsKey("scheduledDate");
        boolean administeredProvided = body != null && body.containsKey("administeredDate");
        ChildVaccination updated = childProfileService.updateVaccination(
                id,
                vacId,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"),
                asString(body != null ? body.get("vaccineName") : null),
                asString(body != null ? body.get("doseNumber") : null),
                asFlexibleLocalDate(body != null ? body.get("scheduledDate") : null, "Ngày dự kiến"),
                scheduledProvided,
                asFlexibleLocalDate(body != null ? body.get("administeredDate") : null, "Ngày tiêm"),
                administeredProvided,
                asString(body != null ? body.get("status") : null),
                asString(body != null ? body.get("notes") : null));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã cập nhật mũi tiêm", updated));
    }

    @DeleteMapping("/{id}/vaccinations/{vacId}")
    public ResponseEntity<ResponseDTO<Void>> deleteVaccination(
            @PathVariable Long id,
            @PathVariable Long vacId,
            Authentication authentication) {
        requireAuthenticated(authentication);
        childProfileService.deleteVaccination(
                id,
                vacId,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa mũi tiêm khỏi lịch tiêm chủng", null));
    }

    private void requireAuthenticated(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để tiếp tục");
        }
    }

    private void rejectDoctorWrite(Authentication authentication) {
        if (hasRole(authentication, "ROLE_DOCTOR") && !isAdmin(authentication)) {
            throw new AccessDeniedException("Bác sĩ chỉ có quyền xem hồ sơ bé có lịch hẹn với mình");
        }
    }

    private boolean isAdmin(Authentication authentication) {
        return hasRole(authentication, "ROLE_ADMIN");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }

    private String asString(Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private LocalDate asLocalDate(Object val) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(String.valueOf(val).trim());
        } catch (Exception ex) {
            throw new RuntimeException("Ngày sinh không đúng định dạng yyyy-MM-dd");
        }
    }

    private LocalDate asFlexibleLocalDate(Object val, String label) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(String.valueOf(val).trim());
        } catch (Exception ex) {
            throw new RuntimeException(label + " không đúng định dạng yyyy-MM-dd");
        }
    }

    private Double asDouble(Object val) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        if (val instanceof Number num) {
            return num.doubleValue();
        }
        try {
            return Double.valueOf(String.valueOf(val).trim());
        } catch (NumberFormatException ex) {
            throw new RuntimeException("Cân nặng không hợp lệ");
        }
    }
}