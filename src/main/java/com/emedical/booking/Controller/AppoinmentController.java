package com.emedical.booking.Controller;

import java.util.List;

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
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.AppoinmentDTO.AppoinmentRequestDTO;
import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.User;
import com.emedical.booking.security.SecurityHelper;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.UserService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping({"/appointment", "/api/appointment"})
@RequiredArgsConstructor
public class AppoinmentController {

    private final AppoinmentService appoinmentService;
    private final UserService userService;
    private final DoctorService doctorService;

    @PostMapping("/public/book")
    public ResponseEntity<ResponseDTO<Appoinment>> bookGuestAppointment(
            @RequestBody BookingRequest bookingRequest) {
        Appoinment appoinment = appoinmentService.bookGuestAppointment(bookingRequest);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đặt lịch khám thành công", appoinment));
    }

    @GetMapping("/public/lookup")
    public ResponseEntity<ResponseDTO<Appoinment>> lookupGuestAppointment(
            @RequestParam Long appointmentId,
            @RequestParam String phone) {
        Appoinment appoinment = appoinmentService.lookupGuestAppointment(appointmentId, phone);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Tra cứu lịch hẹn thành công", appoinment));
    }

    @GetMapping("/public/by-phone")
    public ResponseEntity<ResponseDTO<List<Appoinment>>> lookupGuestAppointmentsByPhone(
            @RequestParam String phone) {
        List<Appoinment> appointments = appoinmentService.lookupGuestAppointmentsByPhone(phone);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Tra cứu danh sách lịch hẹn thành công", appointments));
    }

    @PostMapping("/public/cancel")
    public ResponseEntity<ResponseDTO<Appoinment>> cancelGuestAppointment(
            @RequestBody(required = false) java.util.Map<String, Object> body,
            @RequestParam(required = false) Long appointmentId,
            @RequestParam(required = false) String phone) {
        Long resolvedId = appointmentId;
        String resolvedPhone = phone;
        if (body != null) {
            if (resolvedId == null && body.get("appointmentId") != null) {
                resolvedId = Long.valueOf(String.valueOf(body.get("appointmentId")));
            }
            if (resolvedPhone == null && body.get("phone") != null) {
                resolvedPhone = String.valueOf(body.get("phone"));
            }
        }
        Appoinment appoinment = appoinmentService.cancelGuestAppointment(resolvedId, resolvedPhone);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Hủy lịch hẹn thành công", appoinment));
    }

    @PostMapping("/public/reschedule")
    public ResponseEntity<ResponseDTO<Appoinment>> rescheduleGuestAppointment(
            @RequestBody(required = false) java.util.Map<String, Object> body,
            @RequestParam(required = false) Long appointmentId,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) Long newSlotId) {
        Long resolvedId = appointmentId;
        String resolvedPhone = phone;
        Long resolvedNewSlotId = newSlotId;
        if (body != null) {
            if (resolvedId == null && body.get("appointmentId") != null) {
                resolvedId = Long.valueOf(String.valueOf(body.get("appointmentId")));
            }
            if (resolvedPhone == null && body.get("phone") != null) {
                resolvedPhone = String.valueOf(body.get("phone"));
            }
            if (resolvedNewSlotId == null && body.get("newSlotId") != null) {
                resolvedNewSlotId = Long.valueOf(String.valueOf(body.get("newSlotId")));
            }
        }
        Appoinment appoinment = appoinmentService.rescheduleGuestAppointment(
                resolvedId, resolvedPhone, resolvedNewSlotId);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đổi lịch hẹn thành công", appoinment));
    }

    @PostMapping("/create")
    public ResponseEntity<ResponseDTO<Appoinment>> createAppointment(
            @RequestBody AppoinmentRequestDTO appoinmentRequestDTO,
            Authentication authentication) {
        SecurityHelper.requireAuthenticated(authentication);
        if (!SecurityHelper.isAdmin(authentication)) {
            User currentUser = userService.getByUsername(authentication.getName());
            if (appoinmentRequestDTO.getPatienId() != null
                    && !appoinmentRequestDTO.getPatienId().equals(currentUser.getUser_id())) {
                throw new AccessDeniedException("Bạn không thể tạo lịch hẹn thay cho người dùng khác");
            }
            appoinmentRequestDTO.setPatienId(currentUser.getUser_id());
        }
        Appoinment appoinment = appoinmentService.createAppointment(appoinmentRequestDTO);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Creating appointment successfully", appoinment));
    }

    @RequestMapping(value = {"/read", "/list"}, method = { RequestMethod.POST, RequestMethod.GET })
    public ResponseEntity<ResponseDTO<List<Appoinment>>> readAppoinments(
            @RequestBody(required = false) AppoinmentRequestDTO appoinmentRequestDTO,
            @RequestParam(required = false) Long patientId,
            Authentication authentication) {
        SecurityHelper.requireAuthenticated(authentication);
        Long targetPatientId = patientId != null
                ? patientId
                : (appoinmentRequestDTO != null ? appoinmentRequestDTO.getPatienId() : null);

        if (SecurityHelper.isAdmin(authentication)) {
            List<Appoinment> appoinments = appoinmentService.readAppointments(targetPatientId);
            return ResponseEntity.ok(new ResponseDTO<>(true, "Reading appointments successfully", appoinments));
        }

        if (SecurityHelper.isDoctor(authentication)) {
            if (targetPatientId != null) {
                throw new AccessDeniedException("Bác sĩ không có quyền tra cứu toàn bộ lịch theo patientId bất kỳ");
            }
            Doctor doctor = doctorService.getByUsername(authentication.getName());
            List<Appoinment> appoinments = appoinmentService.getAppointmentsByDoctor(doctor.getDoctor_id());
            return ResponseEntity.ok(new ResponseDTO<>(true, "Reading appointments successfully", appoinments));
        }

        User currentUser = userService.getByUsername(authentication.getName());
        if (targetPatientId != null && !targetPatientId.equals(currentUser.getUser_id())) {
            throw new AccessDeniedException("Bạn không có quyền xem lịch hẹn của người dùng khác");
        }
        List<Appoinment> appoinments = appoinmentService.readAppointments(currentUser.getUser_id());
        return ResponseEntity.ok(new ResponseDTO<>(true, "Reading appointments successfully", appoinments));
    }

    @PutMapping("/update")
    public ResponseEntity<ResponseDTO<Appoinment>> updateAppoinment(
            @RequestBody AppoinmentRequestDTO appoinmentRequestDTO,
            Authentication authentication) {
        if (appoinmentRequestDTO.getAppoinmentId() == null) {
            throw new RuntimeException("Cần cung cấp appoinmentId để cập nhật lịch hẹn");
        }
        appoinmentService.verifyAppointmentAccess(appoinmentRequestDTO.getAppoinmentId(), authentication);
        if (!SecurityHelper.isStaff(authentication) && appoinmentRequestDTO.getStatus() != null) {
            throw new AccessDeniedException("Bệnh nhân không có quyền tự thay đổi trạng thái lịch hẹn");
        }
        Appoinment appoinment = appoinmentService.updateAppoinment(appoinmentRequestDTO);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Updating appointment successfully", appoinment));
    }

    @RequestMapping(value = "/cancel/{id}", method = { RequestMethod.POST, RequestMethod.PUT })
    public ResponseEntity<ResponseDTO<Appoinment>> cancelAppointment(
            @PathVariable Long id,
            Authentication authentication) {
        appoinmentService.verifyAppointmentAccess(id, authentication);
        Appoinment appoinment = appoinmentService.cancelAppointment(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Hủy lịch hẹn thành công", appoinment));
    }

    @DeleteMapping("/delete/{id}")
    public ResponseEntity<ResponseDTO<Appoinment>> deleteAppointment(
            @PathVariable Long id,
            Authentication authentication) {
        appoinmentService.verifyAppointmentAccess(id, authentication);
        Appoinment appoinment = appoinmentService.deleteAppointment(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Xóa lịch hẹn thành công", appoinment));
    }
}
