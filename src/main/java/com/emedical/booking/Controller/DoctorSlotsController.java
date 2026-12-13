package com.emedical.booking.Controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.DoctorSlotDTO.AvailableSlotOptionDTO;
import com.emedical.booking.dto.DoctorSlotDTO.BatchSyncSlotsRequest;
import com.emedical.booking.dto.DoctorSlotDTO.GenerateSlotsDTO;
import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.DoctorSlotsService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/doctor-slots", "/api/doctor-slots"})
@RequiredArgsConstructor
public class DoctorSlotsController {

    private final DoctorSlotsService doctorSlotsService;
    private final DoctorService doctorService;

    @PostMapping("/create")
    public ResponseEntity<ResponseDTO<List<DoctorSlot>>> createDoctorSlots(
            @RequestBody GenerateSlotsDTO generateSlotsDTO,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        if (!isAdmin(authentication)) {
            Doctor currentDoctor = doctorService.getByUsername(authentication.getName());
            if (generateSlotsDTO.getDoctorId() != null
                    && !generateSlotsDTO.getDoctorId().equals(currentDoctor.getDoctor_id())) {
                throw new AccessDeniedException("Bạn không có quyền tạo khung giờ cho bác sĩ khác");
            }
            generateSlotsDTO.setDoctorId(currentDoctor.getDoctor_id());
        }
        List<DoctorSlot> doctorSlots = doctorSlotsService.createDoctorSlots(generateSlotsDTO);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Creating doctor slots successfully", doctorSlots));
    }

    @RequestMapping(value = "/read", method = { RequestMethod.POST, RequestMethod.GET })
    public ResponseEntity<ResponseDTO<List<DoctorSlot>>> readDoctorSlots(
            @RequestBody(required = false) GenerateSlotsDTO generateSlotsDTO,
            @RequestParam(required = false) Long doctorId,
            Authentication authentication) {
        Long targetDoctorId = doctorId != null
                ? doctorId
                : (generateSlotsDTO != null ? generateSlotsDTO.getDoctorId() : null);
        List<DoctorSlot> doctorSlots = doctorSlotsService.readDoctorSlots(targetDoctorId);
        boolean isStaff = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_DOCTOR".equals(a.getAuthority()));
        if (!isStaff) {
            doctorSlots = doctorSlots.stream()
                    .filter(slot -> slot.getDoctor() != null
                            && slot.getDoctor().isActive()
                            && DoctorService.isAllowedSpecialty(slot.getDoctor().getSpecialty()))
                    .toList();
        }
        return ResponseEntity.ok(new ResponseDTO<>(true, "Reading doctor slots successfully", doctorSlots));
    }

    @GetMapping("/available")
    public ResponseEntity<ResponseDTO<List<AvailableSlotOptionDTO>>> getAvailableSlots(
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String specialty,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        String resolvedDept = (department != null && !department.isBlank()) ? department : specialty;
        List<AvailableSlotOptionDTO> available = doctorSlotsService.getAvailableSlotsByDepartmentAndDate(resolvedDept, date);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy khung giờ trống theo chuyên khoa thành công", available));
    }

    @PostMapping("/batch-sync")
    public ResponseEntity<ResponseDTO<Map<String, Object>>> batchSyncDoctorSlots(
            @RequestBody BatchSyncSlotsRequest request,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        if (!isAdmin(authentication)) {
            Doctor currentDoctor = doctorService.getByUsername(authentication.getName());
            if (request.getDoctorId() != null && !request.getDoctorId().equals(currentDoctor.getDoctor_id())) {
                throw new AccessDeniedException("Bạn không có quyền cập nhật khung giờ của bác sĩ khác");
            }
            request.setDoctorId(currentDoctor.getDoctor_id());
        }
        Map<String, Object> result = doctorSlotsService.batchSyncDoctorSlots(request);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lưu lịch khám thành công", result));
    }

    @PutMapping("/update")
    public ResponseEntity<ResponseDTO<DoctorSlot>> updateDoctorSlots(
            @RequestBody GenerateSlotsDTO generateSlotsDTO,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        if (!isAdmin(authentication)) {
            Doctor currentDoctor = doctorService.getByUsername(authentication.getName());
            doctorSlotsService.verifySlotOwnership(generateSlotsDTO.getDoctorSlotId(), currentDoctor.getDoctor_id());
        }
        DoctorSlot doctorSlot = doctorSlotsService.updateDoctorSlots(generateSlotsDTO);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Updating doctor slot successfully", doctorSlot));
    }

    @RequestMapping(value = {"/delete", "/delete/{id}"}, method = { RequestMethod.DELETE, RequestMethod.POST })
    public ResponseEntity<ResponseDTO<DoctorSlot>> deleteDoctorSlot(
            @PathVariable(required = false) Long id,
            @RequestBody(required = false) GenerateSlotsDTO generateSlotsDTO,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        Long targetSlotId = id != null
                ? id
                : (generateSlotsDTO != null ? generateSlotsDTO.getDoctorSlotId() : null);
        if (!isAdmin(authentication)) {
            Doctor currentDoctor = doctorService.getByUsername(authentication.getName());
            doctorSlotsService.verifySlotOwnership(targetSlotId, currentDoctor.getDoctor_id());
        }
        DoctorSlot doctorSlot = doctorSlotsService.deleteDoctorSlot(targetSlotId);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Deleting doctor slot successfully", doctorSlot));
    }

    private void requireDoctorOrAdmin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để tiếp tục");
        }
        boolean allowed = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_DOCTOR".equals(a.getAuthority()));
        if (!allowed) {
            throw new AccessDeniedException("Chỉ bác sĩ hoặc quản trị viên mới có quyền thao tác khung giờ");
        }
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
