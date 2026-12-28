package com.emedical.booking.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.MedicineInventory;
import com.emedical.booking.entity.OnlineConsultation;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.MedicineInventoryRepository;
import com.emedical.booking.repository.OnlineConsultationRepository;
import com.emedical.booking.util.ClinicTextUtils;
import com.emedical.booking.util.ClinicTimeConstants;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@Transactional
@RequiredArgsConstructor
public class StaffOperationsService {

    private final OnlineConsultationRepository consultationRepository;
    private final MedicineInventoryRepository inventoryRepository;
    private final Medical_recordsRepository medicalRecordsRepository;
    private final AppoinmentService appoinmentService;

    // ==================== TƯ VẤN ONLINE ====================
    public OnlineConsultation submitPublicConsultation(String phone, String symptomNote) {
        String normalized = ClinicTextUtils.normalizePhoneDigits(phone);
        if (normalized == null || normalized.length() < 8) {
            throw new IllegalArgumentException("Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số).");
        }
        LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
        OnlineConsultation item = OnlineConsultation.builder()
                .phone(normalized)
                .symptomNote(symptomNote != null ? symptomNote.trim() : null)
                .status("PENDING")
                .createdAt(now)
                .updatedAt(now)
                .build();
        return consultationRepository.save(item);
    }

    public List<OnlineConsultation> getAllConsultations() {
        return consultationRepository.findAllByOrderByCreatedAtDesc();
    }

    public OnlineConsultation updateConsultation(Long id, String status, String staffReply, String handlerUsername) {
        OnlineConsultation item = consultationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu tư vấn ID: " + id));
        if (status != null && !status.isBlank()) {
            String upper = status.trim().toUpperCase();
            if (!"PENDING".equals(upper) && !"CONTACTED".equals(upper)) {
                throw new IllegalArgumentException("Trạng thái tư vấn không hợp lệ.");
            }
            item.setStatus(upper);
        }
        if (staffReply != null) {
            item.setStaffReply(staffReply.trim());
        }
        item.setHandledBy(handlerUsername);
        item.setUpdatedAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE));
        return consultationRepository.save(item);
    }

    // ==================== HÀNG ĐỢI VẮNG MẶT (CSKH) ====================
    public List<Appoinment> getNoShowAppointments() {
        return appoinmentService.getNoShowAppointments();
    }

    public Appoinment requeueNoShowAfter10(Long appointmentId, String note) {
        return appoinmentService.requeueNoShowAfter10(appointmentId, note);
    }

    public Appoinment cancelNoShow(Long appointmentId, String reason) {
        return appoinmentService.cancelNoShow(appointmentId, reason);
    }

    // ==================== ĐƠN THUỐC CHỜ PHÁT ====================
    public List<Medical_records> getPrescriptionsForPharmacy() {
        return medicalRecordsRepository.findAll().stream()
                .filter(r -> (r.getPrescription() != null && !r.getPrescription().isBlank())
                        || (r.getPrescriptionItemsJson() != null && !r.getPrescriptionItemsJson().isBlank()
                                && !"[]".equals(r.getPrescriptionItemsJson().trim())))
                .sorted(java.util.Comparator
                        .comparing((Medical_records r) -> "DISPENSED".equalsIgnoreCase(r.getPharmacyStatus()) ? 1 : 0)
                        .thenComparing(Medical_records::getMedical_id, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .toList();
    }

    public Medical_records dispensePrescription(Long medicalId, String staffUsername) {
        Medical_records record = medicalRecordsRepository.findById(medicalId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn thuốc / hồ sơ bệnh án ID: " + medicalId));
        record.setPharmacyStatus("DISPENSED");
        record.setDispensedBy(staffUsername);
        record.setDispensedAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE));
        return medicalRecordsRepository.save(record);
    }

    // ==================== KHO THUỐC ====================
    public List<MedicineInventory> getAllInventory() {
        return inventoryRepository.findAllByOrderByNameAsc();
    }

    public MedicineInventory createMedicine(MedicineInventory req) {
        if (req == null || req.getName() == null || req.getName().isBlank()) {
            throw new IllegalArgumentException("Tên thuốc không được để trống.");
        }
        String unit = (req.getUnit() != null && !req.getUnit().isBlank()) ? req.getUnit().trim() : "Viên";
        int qty = req.getStockQuantity() != null ? Math.max(0, req.getStockQuantity()) : 0;
        int threshold = req.getLowStockThreshold() != null ? Math.max(0, req.getLowStockThreshold()) : 20;

        MedicineInventory item = MedicineInventory.builder()
                .name(req.getName().trim())
                .unit(unit)
                .stockQuantity(qty)
                .lowStockThreshold(threshold)
                .note(req.getNote() != null ? req.getNote().trim() : null)
                .updatedAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE))
                .build();
        return inventoryRepository.save(item);
    }

    public MedicineInventory updateMedicine(Long id, MedicineInventory req) {
        MedicineInventory existing = inventoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thuốc ID: " + id));
        if (req.getName() != null && !req.getName().isBlank()) {
            existing.setName(req.getName().trim());
        }
        if (req.getUnit() != null && !req.getUnit().isBlank()) {
            existing.setUnit(req.getUnit().trim());
        }
        if (req.getStockQuantity() != null) {
            existing.setStockQuantity(Math.max(0, req.getStockQuantity()));
        }
        if (req.getLowStockThreshold() != null) {
            existing.setLowStockThreshold(Math.max(0, req.getLowStockThreshold()));
        }
        if (req.getNote() != null) {
            existing.setNote(req.getNote().trim());
        }
        existing.setUpdatedAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE));
        return inventoryRepository.save(existing);
    }

    public void deleteMedicine(Long id) {
        MedicineInventory existing = inventoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy thuốc ID: " + id));
        inventoryRepository.delete(existing);
    }
}
