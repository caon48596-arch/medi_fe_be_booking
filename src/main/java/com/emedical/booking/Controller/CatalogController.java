package com.emedical.booking.Controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.service.ClinicCatalogService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/catalog", "/api/catalog"})
@RequiredArgsConstructor
public class CatalogController {

    private final ClinicCatalogService clinicCatalogService;

    @GetMapping("/tree")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> getPublicCatalogTree() {
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Lấy danh mục Khoa - Bệnh - Triệu chứng thành công",
                clinicCatalogService.getCatalogTree(false)));
    }

    @PostMapping("/suggest-department")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> suggestDepartment(
            @RequestBody(required = false) Map<String, Object> body) {
        Integer age = null;
        List<String> symptoms = List.of();
        String freeText = null;
        if (body != null) {
            Object rawAge = body.get("age");
            if (rawAge instanceof Number num) {
                age = num.intValue();
            } else if (rawAge != null && !String.valueOf(rawAge).isBlank()) {
                try {
                    age = Integer.valueOf(String.valueOf(rawAge).trim());
                } catch (NumberFormatException ex) {
                    throw new RuntimeException("Tuổi bệnh nhân phải là số hợp lệ");
                }
            }
            Object rawSymptoms = body.get("symptoms");
            if (rawSymptoms instanceof List<?> list) {
                symptoms = list.stream().map(String::valueOf).toList();
            }
            if (body.get("freeText") != null) {
                freeText = String.valueOf(body.get("freeText"));
            }
        }
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Gợi ý khoa phù hợp thành công",
                clinicCatalogService.suggestDepartment(age, symptoms, freeText)));
    }
}
