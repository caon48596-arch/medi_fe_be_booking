package com.emedical.booking.Controller;

import java.time.LocalDate;
import java.util.List;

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

import com.emedical.booking.dto.Medical_recorDTO.Medical_recordReponse;
import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.Medical_recordsService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/medical-records", "/api/medical-records"})
@RequiredArgsConstructor
public class Medical_recordsController {

    private final Medical_recordsService medical_recordsService;
    private final DoctorService doctorService;

    @PostMapping("/create")
    public ResponseEntity<ResponseDTO<Medical_records>> createMedical(
            @RequestBody Medical_recordReponse medical_recordReponse,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        if (!isAdmin(authentication)) {
            Doctor currentDoctor = doctorService.getByUsername(authentication.getName());
            if (medical_recordReponse.getDoctorId() != null
                    && !medical_recordReponse.getDoctorId().equals(currentDoctor.getDoctor_id())) {
                throw new AccessDeniedException("Bạn không thể tạo hồ sơ bệnh án dưới tên bác sĩ khác");
            }
            if (medical_recordReponse.getDoctorUsername() != null
                    && !medical_recordReponse.getDoctorUsername().isBlank()
                    && !medical_recordReponse.getDoctorUsername().equalsIgnoreCase(currentDoctor.getUsername())) {
                throw new AccessDeniedException("Bạn không thể tạo hồ sơ bệnh án dưới tên bác sĩ khác");
            }
            medical_recordReponse.setDoctorId(currentDoctor.getDoctor_id());
            medical_recordReponse.setDoctorUsername(currentDoctor.getUsername());
        }
        Medical_records medical_records = medical_recordsService.createMedical(
                medical_recordReponse,
                authentication.getName(),
                isAdmin(authentication));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Creating medical record successfully", medical_records));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO<Medical_records>> getMedicalRecordById(
            @PathVariable Long id,
            Authentication authentication) {
        requireAuthenticated(authentication);
        Medical_records record = medical_recordsService.getMedicalRecordById(
                id,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy phiếu khám thành công", record));
    }

    @GetMapping("/by-appointment/{appointmentId}")
    public ResponseEntity<ResponseDTO<Medical_records>> getMedicalRecordByAppointmentId(
            @PathVariable Long appointmentId,
            Authentication authentication) {
        requireAuthenticated(authentication);
        Medical_records record = medical_recordsService.getMedicalRecordByAppointmentId(
                appointmentId,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy phiếu khám theo lịch hẹn thành công", record));
    }

    @GetMapping("/patient-history")
    public ResponseEntity<ResponseDTO<List<Medical_records>>> getPatientHistory(
            @RequestParam(required = false) Long appointmentId,
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long childProfileId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String department,
            Authentication authentication) {
        requireAuthenticated(authentication);
        List<Medical_records> history = medical_recordsService.getPatientHistory(
                appointmentId,
                patientId,
                childProfileId,
                from,
                to,
                department,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_DOCTOR"));
        return ResponseEntity.ok(new ResponseDTO<>(true, "Lấy lịch sử khám bệnh nhân thành công", history));
    }

    @RequestMapping(value = {"/read", "/list"}, method = { RequestMethod.POST, RequestMethod.GET })
    public ResponseEntity<ResponseDTO<List<Medical_records>>> readMedical_records(
            @RequestBody(required = false) Medical_recordReponse medical_recordReponse,
            @RequestParam(required = false) Long medicalRecordId,
            Authentication authentication) {
        requireAuthenticated(authentication);
        Long targetRecordId = medicalRecordId != null
                ? medicalRecordId
                : (medical_recordReponse != null ? medical_recordReponse.getMedical_recordId() : null);

        List<Medical_records> records;
        if (isAdmin(authentication)) {
            records = medical_recordsService.readMedicalRecords(targetRecordId);
        } else if (hasRole(authentication, "ROLE_DOCTOR")) {
            records = medical_recordsService.readMedicalRecordsForDoctor(authentication.getName(), targetRecordId);
        } else {
            records = medical_recordsService.readMedicalRecordsForPatient(authentication.getName(), targetRecordId);
        }
        return ResponseEntity.ok(new ResponseDTO<>(true, "Reading medical records successfully", records));
    }

    @PutMapping("/update")
    public ResponseEntity<ResponseDTO<Medical_records>> updateMedical_records(
            @RequestBody Medical_recordReponse medical_recordReponse,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        if (!isAdmin(authentication)) {
            medical_recordsService.verifyDoctorOwnership(
                    medical_recordReponse.getMedical_recordId(),
                    authentication.getName());
        }
        Medical_records medical_records = medical_recordsService.updatMedical_records(medical_recordReponse);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Updating medical record successfully", medical_records));
    }

    @RequestMapping(value = {"/delete", "/delete/{id}"}, method = { RequestMethod.DELETE, RequestMethod.POST })
    public ResponseEntity<ResponseDTO<Medical_records>> deleteMedical_records(
            @PathVariable(required = false) Long id,
            @RequestBody(required = false) Medical_recordReponse medical_recordReponse,
            Authentication authentication) {
        requireDoctorOrAdmin(authentication);
        Long targetRecordId = id != null
                ? id
                : (medical_recordReponse != null ? medical_recordReponse.getMedical_recordId() : null);
        if (!isAdmin(authentication)) {
            medical_recordsService.verifyDoctorOwnership(targetRecordId, authentication.getName());
        }
        Medical_records medical_records = medical_recordsService.deleteMedicalRecord(targetRecordId);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Deleting medical record successfully", medical_records));
    }

    private void requireAuthenticated(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để tiếp tục");
        }
    }

    private void requireDoctorOrAdmin(Authentication authentication) {
        requireAuthenticated(authentication);
        if (!isAdmin(authentication) && !hasRole(authentication, "ROLE_DOCTOR")) {
            throw new AccessDeniedException("Chỉ bác sĩ hoặc quản trị viên mới có quyền thao tác hồ sơ bệnh án");
        }
    }

    private boolean isAdmin(Authentication authentication) {
        return hasRole(authentication, "ROLE_ADMIN");
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }
}
