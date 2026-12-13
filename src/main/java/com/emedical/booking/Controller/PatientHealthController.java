package com.emedical.booking.Controller;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.entity.PatientHealthMetric;
import com.emedical.booking.service.PatientHealthService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/health-metrics", "/api/health-metrics"})
@RequiredArgsConstructor
public class PatientHealthController {

    private final PatientHealthService patientHealthService;

    @PostMapping
    public ResponseEntity<ResponseDTO<PatientHealthMetric>> createMetric(
            @RequestBody Map<String, Object> body,
            Authentication authentication) {
        requireAuthenticated(authentication);
        if (!hasRole(authentication, "ROLE_USER") || hasRole(authentication, "ROLE_DOCTOR") || isAdmin(authentication)) {
            throw new AccessDeniedException("Chỉ tài khoản bệnh nhân / phụ huynh (ROLE_USER) mới tự ghi chỉ số sức khỏe");
        }
        PatientHealthMetric created = patientHealthService.createMetric(
                authentication.getName(),
                asLocalDateTime(body != null ? body.get("measuredAt") : null),
                asInteger(body != null ? body.get("systolicBp") : null, "Huyết áp tâm thu"),
                asInteger(body != null ? body.get("diastolicBp") : null, "Huyết áp tâm trương"),
                asDouble(body != null ? body.get("bloodSugar") : null, "Đường huyết"),
                asString(body != null ? body.get("bloodSugarUnit") : null),
                asString(body != null ? body.get("measurementContext") : null),
                asString(body != null ? body.get("note") : null));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã lưu chỉ số sức khỏe", created));
    }

    @GetMapping
    public ResponseEntity<ResponseDTO<List<PatientHealthMetric>>> listMyMetrics(Authentication authentication) {
        requireAuthenticated(authentication);
        if (!hasRole(authentication, "ROLE_USER")) {
            throw new AccessDeniedException("Vui lòng dùng endpoint /patient/{id} cho bác sĩ hoặc quản trị viên");
        }
        List<PatientHealthMetric> list = patientHealthService.listMyMetrics(authentication.getName());
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy lịch sử chỉ số sức khỏe thành công", list));
    }

    @GetMapping("/patient/{patientUserId}")
    public ResponseEntity<ResponseDTO<List<PatientHealthMetric>>> listPatientMetrics(
            @PathVariable Long patientUserId,
            Authentication authentication) {
        requireAuthenticated(authentication);
        List<PatientHealthMetric> list = patientHealthService.listPatientMetrics(
                patientUserId,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy lịch sử chỉ số sức khỏe bệnh nhân thành công", list));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO<Void>> deleteMetric(
            @PathVariable Long id,
            Authentication authentication) {
        requireAuthenticated(authentication);
        if (hasRole(authentication, "ROLE_DOCTOR") && !isAdmin(authentication)) {
            throw new AccessDeniedException("Bác sĩ không có quyền xóa chỉ số sức khỏe của bệnh nhân");
        }
        patientHealthService.deleteMetric(id, authentication.getName(), isAdmin(authentication));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa bản ghi chỉ số sức khỏe", null));
    }

    @GetMapping("/follow-ups")
    public ResponseEntity<ResponseDTO<List<Map<String, Object>>>> listFollowUps(Authentication authentication) {
        requireAuthenticated(authentication);
        List<Map<String, Object>> list = patientHealthService.listFollowUps(
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy danh sách lịch tái khám thành công", list));
    }

    private void requireAuthenticated(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để tiếp tục");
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

    private LocalDateTime asLocalDateTime(Object val) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(String.valueOf(val).trim());
        } catch (Exception ex) {
            throw new RuntimeException("Thời điểm đo không đúng định dạng yyyy-MM-ddTHH:mm");
        }
    }

    private Integer asInteger(Object val, String label) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        if (val instanceof Number num) {
            return num.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(val).trim());
        } catch (NumberFormatException ex) {
            throw new RuntimeException(label + " không hợp lệ");
        }
    }

    private Double asDouble(Object val, String label) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        if (val instanceof Number num) {
            return num.doubleValue();
        }
        try {
            return Double.valueOf(String.valueOf(val).trim());
        } catch (NumberFormatException ex) {
            throw new RuntimeException(label + " không hợp lệ");
        }
    }
}
