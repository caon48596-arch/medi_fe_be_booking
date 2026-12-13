package com.emedical.booking.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import com.emedical.booking.dto.DoctorSlotDTO.AvailableSlotOptionDTO;
import com.emedical.booking.dto.DoctorSlotDTO.BatchSyncSlotsRequest;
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
    public static final LocalTime CLINIC_OPEN_TIME = LocalTime.of(7, 30);
    public static final LocalTime CLINIC_CLOSE_TIME = LocalTime.of(20, 0);
    private static final Set<Integer> ALLOWED_DURATIONS = Set.of(15, 30, 45, 60);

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
        validateOperatingHours(currentTime, endTime);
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
        validateOperatingHours(start, end);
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
        if (startTime.isBefore(CLINIC_OPEN_TIME) || !startTime.isBefore(CLINIC_CLOSE_TIME)) {
            throw new IllegalArgumentException("Khung giờ khám chỉ được phép từ 07:30 đến 20:00");
        }
        List<DoctorSlot> rawCandidates = doctorSlotRepository.findAvailableSlotsByDateAndStartTime(date, startTime);
        List<DoctorSlot> eligibleCandidates = new ArrayList<>();
        for (DoctorSlot candidate : rawCandidates) {
            Doctor candidateDoc = candidate.getDoctor();
            if (candidateDoc == null || !candidateDoc.isActive()
                    || !DoctorService.isAllowedSpecialty(candidateDoc.getSpecialty())) {
                continue;
            }
            if (candidate.getEndTime() != null && candidate.getEndTime().isAfter(CLINIC_CLOSE_TIME)) {
                continue;
            }
            if (matchesSpecialty(candidateDoc, specialty)) {
                eligibleCandidates.add(candidate);
            }
        }

        if (eligibleCandidates.isEmpty()) {
            return Optional.empty();
        }

        Map<Long, Long> appointmentLoadByDoctor = new HashMap<>();
        eligibleCandidates.sort(Comparator
                .comparingLong((DoctorSlot slot) -> {
                    Long docId = slot.getDoctor().getDoctor_id();
                    return appointmentLoadByDoctor.computeIfAbsent(docId,
                            id -> appoinmentRepository.countActiveByDoctorAndDate(id, date));
                })
                .thenComparingLong(slot -> slot.getDoctor().getDoctor_id())
                .thenComparingLong(DoctorSlot::getDoctorSlot_Id));

        for (DoctorSlot candidate : eligibleCandidates) {
            int updated = doctorSlotRepository.occupySlotAtomically(candidate.getDoctorSlot_Id());
            if (updated > 0) {
                return doctorSlotRepository.findByDoctorSlot_Id(candidate.getDoctorSlot_Id());
            }
        }
        return Optional.empty();
    }

    public List<AvailableSlotOptionDTO> getAvailableSlotsByDepartmentAndDate(String department, LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now(CLINIC_ZONE);
        LocalDate today = LocalDate.now(CLINIC_ZONE);
        if (targetDate.isBefore(today)) {
            return List.of();
        }
        LocalTime now = LocalTime.now(CLINIC_ZONE);

        List<DoctorSlot> availableSlots = doctorSlotRepository.findAvailableSlotsByDate(targetDate);
        Map<String, Set<Long>> doctorIdsByTimeKey = new LinkedHashMap<>();
        Map<String, LocalTime[]> timeRangeByKey = new TreeMap<>();

        for (DoctorSlot slot : availableSlots) {
            Doctor doc = slot.getDoctor();
            if (doc == null || !doc.isActive() || !DoctorService.isAllowedSpecialty(doc.getSpecialty())) {
                continue;
            }
            if (!matchesSpecialty(doc, department)) {
                continue;
            }
            LocalTime start = slot.getStartTime();
            LocalTime end = slot.getEndTime();
            if (start == null || end == null || !start.isBefore(end)) {
                continue;
            }
            if (start.isBefore(CLINIC_OPEN_TIME) || end.isAfter(CLINIC_CLOSE_TIME)) {
                continue;
            }
            if (targetDate.isEqual(today) && !start.isAfter(now)) {
                continue;
            }
            String key = start.toString() + "|" + end.toString();
            timeRangeByKey.putIfAbsent(key, new LocalTime[] { start, end });
            doctorIdsByTimeKey.computeIfAbsent(key, k -> new HashSet<>()).add(doc.getDoctor_id());
        }

        List<AvailableSlotOptionDTO> result = new ArrayList<>();
        for (Map.Entry<String, LocalTime[]> entry : timeRangeByKey.entrySet()) {
            LocalTime start = entry.getValue()[0];
            LocalTime end = entry.getValue()[1];
            int count = doctorIdsByTimeKey.getOrDefault(entry.getKey(), Set.of()).size();
            if (count > 0) {
                result.add(AvailableSlotOptionDTO.builder()
                        .startTime(start)
                        .endTime(end)
                        .availableCount(count)
                        .session(resolveSession(start))
                        .build());
            }
        }
        result.sort(Comparator.comparing(AvailableSlotOptionDTO::getStartTime)
                .thenComparing(AvailableSlotOptionDTO::getEndTime));
        return result;
    }

    public Map<String, Object> batchSyncDoctorSlots(BatchSyncSlotsRequest request) {
        if (request == null || request.getDoctorId() == null) {
            throw new IllegalArgumentException("Thiếu thông tin bác sĩ để lưu khung giờ");
        }
        Doctor doctor = doctorRepository.findById(request.getDoctorId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bác sĩ"));

        if (request.getDates() == null || request.getDates().isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất một ngày khám");
        }
        if (request.getDurationMinutes() != null && !ALLOWED_DURATIONS.contains(request.getDurationMinutes())) {
            throw new IllegalArgumentException("Thời lượng ca khám chỉ hỗ trợ 15, 30, 45 hoặc 60 phút");
        }

        LocalDate today = LocalDate.now(CLINIC_ZONE);
        List<LocalDate> distinctDates = request.getDates().stream()
                .filter(d -> d != null)
                .distinct()
                .sorted()
                .toList();
        if (distinctDates.isEmpty()) {
            throw new IllegalArgumentException("Danh sách ngày khám không hợp lệ");
        }
        for (LocalDate d : distinctDates) {
            if (d.isBefore(today)) {
                throw new IllegalArgumentException("Không thể tạo hoặc sửa khung giờ cho ngày trong quá khứ");
            }
        }

        Map<String, BatchSyncSlotsRequest.TimeRangeDTO> selectedByKey = new LinkedHashMap<>();
        if (request.getSlots() != null) {
            for (BatchSyncSlotsRequest.TimeRangeDTO range : request.getSlots()) {
                if (range == null) {
                    continue;
                }
                validateOperatingHours(range.getStartTime(), range.getEndTime());
                String key = range.getStartTime() + "|" + range.getEndTime();
                selectedByKey.putIfAbsent(key, range);
            }
        }

        List<DoctorSlot> allDoctorSlots = doctorSlotRepository.findByDoctorId(doctor.getDoctor_id());
        int createdCount = 0;
        int deletedCount = 0;
        int preservedBookedCount = 0;
        List<DoctorSlot> toCreate = new ArrayList<>();
        List<DoctorSlot> toDelete = new ArrayList<>();

        for (LocalDate targetDate : distinctDates) {
            List<DoctorSlot> daySlots = allDoctorSlots.stream()
                    .filter(s -> targetDate.equals(s.getWorkDate() != null ? s.getWorkDate() : s.getDate()))
                    .toList();

            List<DoctorSlot> bookedSlots = new ArrayList<>();
            Set<String> keptKeys = new HashSet<>();

            for (DoctorSlot slot : daySlots) {
                if (slot.isBook()) {
                    bookedSlots.add(slot);
                    preservedBookedCount++;
                    if (slot.getStartTime() != null && slot.getEndTime() != null) {
                        keptKeys.add(slot.getStartTime() + "|" + slot.getEndTime());
                    }
                    continue;
                }
                String key = (slot.getStartTime() != null && slot.getEndTime() != null)
                        ? slot.getStartTime() + "|" + slot.getEndTime()
                        : "";
                if (selectedByKey.containsKey(key) && !keptKeys.contains(key)) {
                    keptKeys.add(key);
                } else {
                    toDelete.add(slot);
                    deletedCount++;
                }
            }

            for (Map.Entry<String, BatchSyncSlotsRequest.TimeRangeDTO> entry : selectedByKey.entrySet()) {
                if (keptKeys.contains(entry.getKey())) {
                    continue;
                }
                LocalTime start = entry.getValue().getStartTime();
                LocalTime end = entry.getValue().getEndTime();
                boolean overlapsBooked = bookedSlots.stream().anyMatch(b ->
                        b.getStartTime() != null && b.getEndTime() != null
                                && start.isBefore(b.getEndTime()) && end.isAfter(b.getStartTime()));
                if (overlapsBooked) {
                    continue;
                }
                DoctorSlot newSlot = new DoctorSlot();
                newSlot.setDoctor(doctor);
                newSlot.setWorkDate(targetDate);
                newSlot.setDate(targetDate);
                newSlot.setStartTime(start);
                newSlot.setEndTime(end);
                newSlot.setActive(true);
                newSlot.setBook(false);
                toCreate.add(newSlot);
                keptKeys.add(entry.getKey());
                createdCount++;
            }
        }

        if (!toDelete.isEmpty()) {
            for (DoctorSlot slot : toDelete) {
                List<Appoinment> linked = appoinmentRepository.findByDoctorSlotId(slot.getDoctorSlot_Id());
                for (Appoinment app : linked) {
                    app.setDoctorSlot(null);
                }
                if (!linked.isEmpty()) {
                    appoinmentRepository.saveAll(linked);
                }
            }
            doctorSlotRepository.deleteAll(toDelete);
        }
        if (!toCreate.isEmpty()) {
            doctorSlotRepository.saveAll(toCreate);
        }

        List<DoctorSlot> updatedSlots = doctorSlotRepository.findByDoctorId(doctor.getDoctor_id());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("createdCount", createdCount);
        summary.put("deletedCount", deletedCount);
        summary.put("preservedBookedCount", preservedBookedCount);
        summary.put("datesCount", distinctDates.size());
        summary.put("slots", updatedSlots);
        return summary;
    }

    public static void validateOperatingHours(LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Giờ bắt đầu và kết thúc không được để trống");
        }
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("Giờ bắt đầu ca phải trước giờ kết thúc ca");
        }
        if (start.isBefore(CLINIC_OPEN_TIME) || end.isAfter(CLINIC_CLOSE_TIME)) {
            throw new IllegalArgumentException("Khung giờ khám chỉ được phép từ 07:30 đến 20:00");
        }
    }

    private String resolveSession(LocalTime start) {
        if (start.isBefore(LocalTime.of(12, 0))) {
            return "MORNING";
        }
        if (start.isBefore(LocalTime.of(18, 0))) {
            return "AFTERNOON";
        }
        return "EVENING";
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
