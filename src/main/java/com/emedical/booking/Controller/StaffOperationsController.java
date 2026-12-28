package com.emedical.booking.Controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.MedicineInventory;
import com.emedical.booking.entity.OnlineConsultation;
import com.emedical.booking.security.SecurityHelper;
import com.emedical.booking.service.StaffOperationsService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class StaffOperationsController {

    private final StaffOperationsService staffOperationsService;

    // Public: gửi yêu cầu tư vấn online từ Trang chủ
    @PostMapping({"/consultations/public", "/api/consultations/public"})
    public ResponseEntity<ResponseDTO<OnlineConsultation>> submitPublicConsultation(
            @RequestBody Map<String, String> body) {
        String phone = body != null ? body.get("phone") : null;
        String symptomNote = body != null ? body.get("symptomNote") : null;
        OnlineConsultation created = staffOperationsService.submitPublicConsultation(phone, symptomNote);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đã gửi yêu cầu tư vấn online. Chuyên viên sẽ liên hệ sớm nhất.",
                created));
    }

    // Staff / Admin: Tư vấn Online
    @GetMapping({"/staff/consultations", "/api/staff/consultations"})
    public ResponseEntity<ResponseDTO<List<OnlineConsultation>>> getConsultations(Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Lấy danh sách tư vấn online thành công",
                staffOperationsService.getAllConsultations()));
    }

    @PutMapping({"/staff/consultations/{id}", "/api/staff/consultations/{id}"})
    public ResponseEntity<ResponseDTO<OnlineConsultation>> updateConsultation(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        String status = body != null ? body.get("status") : null;
        String staffReply = body != null ? body.get("staffReply") : null;
        OnlineConsultation updated = staffOperationsService.updateConsultation(
                id, status, staffReply, authentication.getName());
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã cập nhật trạng thái tư vấn", updated));
    }

    // Staff / Admin: Hàng đợi gọi lại (Vắng mặt)
    @GetMapping({"/staff/no-shows", "/api/staff/no-shows"})
    public ResponseEntity<ResponseDTO<List<Appoinment>>> getNoShows(Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Lấy danh sách hàng đợi gọi lại thành công",
                staffOperationsService.getNoShowAppointments()));
    }

    @PostMapping({"/staff/no-shows/{id}/requeue", "/api/staff/no-shows/{id}/requeue"})
    public ResponseEntity<ResponseDTO<Appoinment>> requeueNoShow(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        String note = body != null ? body.get("note") : null;
        Appoinment updated = staffOperationsService.requeueNoShowAfter10(id, note);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đã xếp bệnh nhân quay lại hàng đợi (sau 10 số, vị trí #" + updated.getQueueOrder() + ")",
                updated));
    }

    @PostMapping({"/staff/no-shows/{id}/cancel", "/api/staff/no-shows/{id}/cancel"})
    public ResponseEntity<ResponseDTO<Appoinment>> cancelNoShow(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        String reason = body != null ? body.get("reason") : null;
        Appoinment updated = staffOperationsService.cancelNoShow(id, reason);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã hủy số do không liên hệ được", updated));
    }

    // Staff / Admin: Đơn thuốc chờ phát
    @GetMapping({"/staff/prescriptions", "/api/staff/prescriptions"})
    public ResponseEntity<ResponseDTO<List<Medical_records>>> getPrescriptions(Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Lấy danh sách đơn thuốc thành công",
                staffOperationsService.getPrescriptionsForPharmacy()));
    }

    @PostMapping({"/staff/prescriptions/{id}/dispense", "/api/staff/prescriptions/{id}/dispense"})
    public ResponseEntity<ResponseDTO<Medical_records>> dispensePrescription(
            @PathVariable Long id,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        Medical_records updated = staffOperationsService.dispensePrescription(id, authentication.getName());
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xác nhận cấp phát thuốc", updated));
    }

    // Staff / Admin: Kiểm kho thuốc
    @GetMapping({"/staff/inventory", "/api/staff/inventory"})
    public ResponseEntity<ResponseDTO<List<MedicineInventory>>> getInventory(Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Lấy danh mục tồn kho thuốc thành công",
                staffOperationsService.getAllInventory()));
    }

    @PostMapping({"/staff/inventory", "/api/staff/inventory"})
    public ResponseEntity<ResponseDTO<MedicineInventory>> createMedicine(
            @RequestBody MedicineInventory req,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đã thêm thuốc vào kho",
                staffOperationsService.createMedicine(req)));
    }

    @PutMapping({"/staff/inventory/{id}", "/api/staff/inventory/{id}"})
    public ResponseEntity<ResponseDTO<MedicineInventory>> updateMedicine(
            @PathVariable Long id,
            @RequestBody MedicineInventory req,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        return ResponseEntity.ok(new ResponseDTO<>(
                true,
                "Đã cập nhật tồn kho thuốc",
                staffOperationsService.updateMedicine(id, req)));
    }

    @DeleteMapping({"/staff/inventory/{id}", "/api/staff/inventory/{id}"})
    public ResponseEntity<ResponseDTO<Void>> deleteMedicine(
            @PathVariable Long id,
            Authentication authentication) {
        SecurityHelper.requireStaffOrAdmin(authentication);
        staffOperationsService.deleteMedicine(id);
        return ResponseEntity.ok(new ResponseDTO<>(true, "Đã xóa thuốc khỏi danh mục kho", null));
    }
}
