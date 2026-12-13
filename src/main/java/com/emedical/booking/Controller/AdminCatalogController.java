package com.emedical.booking.Controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.entity.ClinicDepartment;
import com.emedical.booking.entity.ClinicDisease;
import com.emedical.booking.entity.ClinicSymptom;
import com.emedical.booking.service.ClinicCatalogService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/admin/catalog", "/api/admin/catalog"})
@RequiredArgsConstructor
public class AdminCatalogController {

    private final ClinicCatalogService clinicCatalogService;

    @GetMapping("/tree")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> getAdminCatalogTree() {
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Lấy toàn bộ danh mục Khoa - Bệnh - Triệu chứng thành công",
                clinicCatalogService.getCatalogTree(true)));
    }

    @PostMapping("/departments")
    public ResponseEntity<ResponseDTO<ClinicDepartment>> createDepartment(@RequestBody Map<String, Object> body) {
        ClinicDepartment created = clinicCatalogService.createDepartment(
                asString(body.get("code")),
                asString(body.get("name")),
                asString(body.get("description")),
                asBoolean(body.get("active")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Thêm khoa thành công", created));
    }

    @PutMapping("/departments/{id}")
    public ResponseEntity<ResponseDTO<ClinicDepartment>> updateDepartment(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        ClinicDepartment updated = clinicCatalogService.updateDepartment(
                id,
                asString(body.get("code")),
                asString(body.get("name")),
                asString(body.get("description")),
                asBoolean(body.get("active")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Cập nhật khoa thành công", updated));
    }

    @DeleteMapping("/departments/{id}")
    public ResponseEntity<ResponseDTO<Void>> deleteDepartment(@PathVariable Long id) {
        clinicCatalogService.deleteDepartment(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa khoa thành công", null));
    }

    @PostMapping("/diseases")
    public ResponseEntity<ResponseDTO<ClinicDisease>> createDisease(@RequestBody Map<String, Object> body) {
        ClinicDisease created = clinicCatalogService.createDisease(
                asLong(body.get("departmentId")),
                asString(body.get("name")),
                asString(body.get("note")),
                asBoolean(body.get("active")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Thêm bệnh lý thành công", created));
    }

    @PutMapping("/diseases/{id}")
    public ResponseEntity<ResponseDTO<ClinicDisease>> updateDisease(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        ClinicDisease updated = clinicCatalogService.updateDisease(
                id,
                asLong(body.get("departmentId")),
                asString(body.get("name")),
                asString(body.get("note")),
                asBoolean(body.get("active")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Cập nhật bệnh lý thành công", updated));
    }

    @DeleteMapping("/diseases/{id}")
    public ResponseEntity<ResponseDTO<Void>> deleteDisease(
            @PathVariable Long id,
            @RequestParam(name = "confirm", defaultValue = "false") boolean confirm) {
        clinicCatalogService.deleteDisease(id, confirm);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa bệnh lý thành công", null));
    }

    @PostMapping("/symptoms")
    public ResponseEntity<ResponseDTO<ClinicSymptom>> createSymptom(@RequestBody Map<String, Object> body) {
        ClinicSymptom created = clinicCatalogService.createSymptom(
                asLong(body.get("diseaseId")),
                asString(body.get("name")),
                asBoolean(body.get("emergency")),
                asBoolean(body.get("active")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Thêm triệu chứng thành công", created));
    }

    @PutMapping("/symptoms/{id}")
    public ResponseEntity<ResponseDTO<ClinicSymptom>> updateSymptom(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        ClinicSymptom updated = clinicCatalogService.updateSymptom(
                id,
                asLong(body.get("diseaseId")),
                asString(body.get("name")),
                asBoolean(body.get("emergency")),
                asBoolean(body.get("active")));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Cập nhật triệu chứng thành công", updated));
    }

    @DeleteMapping("/symptoms/{id}")
    public ResponseEntity<ResponseDTO<Void>> deleteSymptom(@PathVariable Long id) {
        clinicCatalogService.deleteSymptom(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa triệu chứng thành công", null));
    }

    private String asString(Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private Long asLong(Object val) {
        if (val == null || String.valueOf(val).isBlank()) {
            return null;
        }
        return Long.valueOf(String.valueOf(val));
    }

    private Boolean asBoolean(Object val) {
        return val != null ? Boolean.valueOf(String.valueOf(val)) : null;
    }
}
