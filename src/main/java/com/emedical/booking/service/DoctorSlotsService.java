package com.emedical.booking.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.emedical.booking.dto.DoctorSlotDTO.GenerateSlotsDTO;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class DoctorSlotsService {

    public static final int DEFAULT_SLOT_DURATION_MINUTES = 60;
    public static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final DoctorSlotRepository doctorSlotRepository;
    private final DoctorRepository doctorRepository;
    private final AppoinmentRepository appoinmentRepository;

    public List<DoctorSlot> createDoctorSlots(GenerateSlotsDTO generateSlotsDTO) {
        log.info("Creating new doctor slots for doctorId: {}", generateSlotsDTO.getDoctorId());
        Doctor doctor = doctorRepository.findById(generateSlotsDTO.getDoctorId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bác sĩ"));

        LocalTime currentTime = generateSlotsDTO.getStartShift();
        Integer durationTime = generateSlotsDTO.getDurationMinutes() != null
                ? generateSlotsDTO.getDurationMinutes()
                : DEFAULT_SLOT_DURATION_MINUTES;
        LocalTime endTime = generateSlotsDTO.getEndShift();
        LocalDate workDate = generateSlotsDTO.getWorkdate();

        if (currentTime == null || endTime == null || durationTime <= 0 || workDate == null) {
            throw new RuntimeException("Thông tin ca làm việc hoặc thời lượng slot không hợp lệ");
        }
        if (!currentTime.isBefore(endTime)) {
            throw new RuntimeException("Giờ bắt đầu ca phải trước giờ kết thúc ca");
        }
        LocalDate today = LocalDate.now(CLINIC_ZONE);
        if (workDate.isBefore(today)) {
            throw new RuntimeException("Không thể tạo slot cho ngày trong quá khứ");
        }
        if (workDate.isEqual(today) && currentTime.isBefore(LocalTime.now(CLINIC_ZONE))) {
            throw new RuntimeException("Không thể tạo slot với giờ bắt đầu đã qua trong ngày");
        }

        Set<LocalTime> existingStartTimes = new HashSet<>();
        for (DoctorSlot existing : doctorSlotRepository.findByDoctorId(doctor.getDoctor_id())) {
            LocalDate existingDate = existing.getWorkDate() != null ? existing.getWorkDate() : existing.getDate();
            if (workDate.equals(existingDate) && existing.getStartTime() != null) {
                existingStartTimes.add(existing.getStartTime());
            }
        }

        List<DoctorSlot> doctorSlots = new ArrayList<>();
        while (currentTime.isBefore(endTime)) {
            LocalTime slotEndTime = currentTime.plusMinutes(durationTime);
            if (slotEndTime.isAfter(endTime)) {
                break;
            }

            if (!existingStartTimes.contains(currentTime)) {
                DoctorSlot doctorSlot = new DoctorSlot();
                doctorSlot.setDoctor(doctor);
                doctorSlot.setWorkDate(workDate);
                doctorSlot.setDate(workDate);
                doctorSlot.setStartTime(currentTime);
                doctorSlot.setEndTime(slotEndTime);
                doctorSlot.setActive(true);
                doctorSlot.setBook(false);
                doctorSlots.add(doctorSlot);
            }

            currentTime = slotEndTime;
        }

        return doctorSlotRepository.saveAll(doctorSlots);
    }

    public List<DoctorSlot> readDoctorSlots(Long doctorId) {
        if (doctorId == null) {
            log.info("Reading all slots");
            return doctorSlotRepository.findAll();
        }
        log.info("Reading all slots for doctorId: {}", doctorId);
        if (!doctorRepository.existsById(doctorId)) {
            log.warn("Doctor not exists");
            return List.of();
        }
        return doctorSlotRepository.findByDoctorId(doctorId);
    }

    public List<DoctorSlot> readDoctorSlots(GenerateSlotsDTO generateSlotsDTO) {
        return readDoctorSlots(generateSlotsDTO != null ? generateSlotsDTO.getDoctorId() : null);
    }

    public List<DoctorSlot> getSlotsByDoctorUsername(String username) {
        log.info("Đang tải danh sách slot khám của bác sĩ {}", username);
        if (username == null || username.isBlank() || "all".equalsIgnoreCase(username)) {
            return doctorSlotRepository.findAll();
        }
        List<DoctorSlot> slots = doctorSlotRepository.findByDoctorUsername(username);
        log.info("Bác sĩ {} hiện có {} slot khám", username, slots.size());
        return slots;
    }

    public DoctorSlot updateDoctorSlots(GenerateSlotsDTO generateSlotsDTO) {
        log.info("Updating doctor slot ID: {}", generateSlotsDTO.getDoctorSlotId());
        DoctorSlot fixDoctorSlot = doctorSlotRepository.findByDoctorSlot_Id(generateSlotsDTO.getDoctorSlotId())
                .orElseThrow(() -> new RuntimeException("Doctor slot is not found"));

        if (generateSlotsDTO.getStartShift() != null) {
            fixDoctorSlot.setStartTime(generateSlotsDTO.getStartShift());
        }
        if (generateSlotsDTO.getEndShift() != null) {
            fixDoctorSlot.setEndTime(generateSlotsDTO.getEndShift());
        }
        if (generateSlotsDTO.getWorkdate() != null) {
            fixDoctorSlot.setWorkDate(generateSlotsDTO.getWorkdate());
            fixDoctorSlot.setDate(generateSlotsDTO.getWorkdate());
        }

        LocalDate slotDate = fixDoctorSlot.getWorkDate() != null ? fixDoctorSlot.getWorkDate() : fixDoctorSlot.getDate();
        LocalTime start = fixDoctorSlot.getStartTime();
        LocalTime end = fixDoctorSlot.getEndTime();
        if (start != null && end != null && !start.isBefore(end)) {
            throw new RuntimeException("Giờ bắt đầu slot phải trước giờ kết thúc");
        }
        LocalDate today = LocalDate.now(CLINIC_ZONE);
        if (slotDate != null && slotDate.isBefore(today)) {
            throw new RuntimeException("Không thể cập nhật slot về ngày trong quá khứ");
        }
        if (slotDate != null && slotDate.isEqual(today) && start != null && start.isBefore(LocalTime.now(CLINIC_ZONE))) {
            throw new RuntimeException("Không thể cập nhật slot về khung giờ đã qua trong ngày");
        }

        return doctorSlotRepository.save(fixDoctorSlot);
    }

    public void verifySlotOwnership(Long slotId, Long currentDoctorId) {
        if (slotId == null) {
            throw new RuntimeException("Thiếu mã khung giờ cần thao tác");
        }
        DoctorSlot slot = doctorSlotRepository.findByDoctorSlot_Id(slotId)
                .orElseThrow(() -> new RuntimeException("Doctor slot is not found"));
        Long ownerDoctorId = slot.getDoctor() != null
                ? slot.getDoctor().getDoctor_id()
                : slot.getDoctor_id();
        if (ownerDoctorId == null || !ownerDoctorId.equals(currentDoctorId)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Bạn không có quyền thao tác trên khung giờ của bác sĩ khác");
        }
    }

    public DoctorSlot deleteDoctorSlot(Long doctorSlotId) {
        log.info("Deleting doctor slot ID: {}", doctorSlotId);
        DoctorSlot deleteDoctorSlot = doctorSlotRepository.findByDoctorSlot_Id(doctorSlotId)
                .orElseThrow(() -> new RuntimeException("Doctor slot is not found"));

        List<Appoinment> linkedAppointments = appoinmentRepository.findByDoctorSlotId(doctorSlotId);
        for (Appoinment app : linkedAppointments) {
            app.setDoctorSlot(null);
        }
        if (!linkedAppointments.isEmpty()) {
            appoinmentRepository.saveAll(linkedAppointments);
        }

        doctorSlotRepository.delete(deleteDoctorSlot);
        return deleteDoctorSlot;
    }

    public DoctorSlot deleteDoctorSlot(GenerateSlotsDTO generateSlotsDTO) {
        return deleteDoctorSlot(generateSlotsDTO != null ? generateSlotsDTO.getDoctorSlotId() : null);
    }

    public DoctorSlot occupySlot(Long slotId) {
        int updated = doctorSlotRepository.occupySlotAtomically(slotId);
        if (updated == 0) {
            DoctorSlot existing = doctorSlotRepository.findByDoctorSlot_Id(slotId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy slot khám"));
            if (!existing.isActive()) {
                throw new RuntimeException("Slot khám này hiện đang tạm khóa");
            }
            throw new RuntimeException("Slot khám này đã được người khác đặt trước đó");
        }
        return doctorSlotRepository.findByDoctorSlot_Id(slotId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy slot khám"));
    }

    public Optional<DoctorSlot> findAndOccupyMatchingSlot(String specialty, LocalDate date, LocalTime startTime) {
        if (date == null || startTime == null) {
            return Optional.empty();
        }
        List<DoctorSlot> candidates = doctorSlotRepository.findAvailableSlotsByDateAndStartTime(date, startTime);
        for (DoctorSlot candidate : candidates) {
            Doctor candidateDoc = candidate.getDoctor();
            if (candidateDoc == null || !candidateDoc.isActive()
                    || !DoctorService.isAllowedSpecialty(candidateDoc.getSpecialty())) {
                continue;
            }
            if (matchesSpecialty(candidateDoc, specialty)) {
                int updated = doctorSlotRepository.occupySlotAtomically(candidate.getDoctorSlot_Id());
                if (updated > 0) {
                    return doctorSlotRepository.findByDoctorSlot_Id(candidate.getDoctorSlot_Id());
                }
            }
        }
        return Optional.empty();
    }

    public DoctorSlot occupySpecificSlot(DoctorSlot slot) {
        if (slot == null || slot.getDoctorSlot_Id() == null) {
            throw new RuntimeException("Slot khám không hợp lệ");
        }
        if (!slot.isBook()) {
            return occupySlot(slot.getDoctorSlot_Id());
        }
        slot.setActive(true);
        slot.setBook(true);
        return doctorSlotRepository.save(slot);
    }

    public void releaseSlot(DoctorSlot slot) {
        if (slot != null) {
            slot.setBook(false);
            doctorSlotRepository.save(slot);
        }
    }

    public List<DoctorSlot> findAvailableReplacementSlots(Long excludedDoctorId, String specialty, LocalDate date) {
        return doctorSlotRepository.findByDoctor_IdNotAndDoctor_SpecialtyAndDateAndIsBooked(
                excludedDoctorId,
                specialty,
                date,
                false);
    }

    private boolean matchesSpecialty(Doctor doctor, String specialty) {
        if (specialty == null || specialty.isBlank() || "ALL".equalsIgnoreCase(specialty.trim())
                || "Đa khoa".equalsIgnoreCase(specialty.trim())) {
            return true;
        }
        if (doctor == null || doctor.getSpecialty() == null) {
            return false;
        }
        String docSpec = doctor.getSpecialty().trim().toLowerCase();
        String target = specialty.trim().toLowerCase();
        String strippedTarget = target.replaceFirst("^khoa\\s+", "").trim();
        return docSpec.equals(target) || docSpec.contains(strippedTarget);
    }
}
