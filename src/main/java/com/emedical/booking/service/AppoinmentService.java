package com.emedical.booking.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import com.emedical.booking.dto.AppoinmentDTO.AppoinmentRequestDTO;
import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.AppointmentStatus;
import com.emedical.booking.entity.ChildProfile;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.security.SecurityHelper;
import com.emedical.booking.util.ClinicSpecialty;
import com.emedical.booking.util.ClinicTextUtils;
import com.emedical.booking.util.ClinicTimeConstants;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@Transactional
@RequiredArgsConstructor
public class AppoinmentService {

    public static final ZoneId CLINIC_ZONE = ClinicTimeConstants.CLINIC_ZONE;

    private static final Map<AppointmentStatus, Set<AppointmentStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(AppointmentStatus.PENDING, EnumSet.of(
                    AppointmentStatus.CONFIRMED,
                    AppointmentStatus.IN_PROGRESS,
                    AppointmentStatus.NO_SHOW_PENDING_CALL,
                    AppointmentStatus.CANCELLED,
                    AppointmentStatus.REJECTED_NO_DOCTOR_AVAILABLE,
                    AppointmentStatus.REASSIGNED_PENDING)),
            Map.entry(AppointmentStatus.REASSIGNED_PENDING, EnumSet.of(
                    AppointmentStatus.CONFIRMED,
                    AppointmentStatus.IN_PROGRESS,
                    AppointmentStatus.NO_SHOW_PENDING_CALL,
                    AppointmentStatus.CANCELLED,
                    AppointmentStatus.REJECTED_NO_DOCTOR_AVAILABLE,
                    AppointmentStatus.REASSIGNED_PENDING)),
            Map.entry(AppointmentStatus.CONFIRMED, EnumSet.of(
                    AppointmentStatus.IN_PROGRESS,
                    AppointmentStatus.COMPLETED,
                    AppointmentStatus.NO_SHOW_PENDING_CALL,
                    AppointmentStatus.CANCELLED)),
            Map.entry(AppointmentStatus.IN_PROGRESS, EnumSet.of(
                    AppointmentStatus.COMPLETED,
                    AppointmentStatus.NO_SHOW_PENDING_CALL,
                    AppointmentStatus.CANCELLED)),
            Map.entry(AppointmentStatus.NO_SHOW_PENDING_CALL, EnumSet.of(
                    AppointmentStatus.CONFIRMED,
                    AppointmentStatus.PENDING,
                    AppointmentStatus.NO_SHOW_CANCELLED,
                    AppointmentStatus.CANCELLED)),
            Map.entry(AppointmentStatus.NO_SHOW_CANCELLED, EnumSet.noneOf(AppointmentStatus.class)),
            Map.entry(AppointmentStatus.COMPLETED, EnumSet.noneOf(AppointmentStatus.class)),
            Map.entry(AppointmentStatus.CANCELLED, EnumSet.noneOf(AppointmentStatus.class)),
            Map.entry(AppointmentStatus.REJECTED_NO_DOCTOR_AVAILABLE, EnumSet.noneOf(AppointmentStatus.class)));

    private final AppoinmentRepository appoinmentRepository;
    private final UserRepository userRepository;
    private final DoctorRepository doctorRepository;
    private final ChildProfileRepository childProfileRepository;
    private final DoctorSlotsService doctorSlotsService;
    private final EmailService emailService;
    private final ClinicCatalogService clinicCatalogService;

    public Appoinment createAppointment(AppoinmentRequestDTO appoinmentRequestDTO) {
        log.info("Creating appointment for patient ID: {}", appoinmentRequestDTO.getPatienId());
        User user = userRepository.findById(appoinmentRequestDTO.getPatienId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin bệnh nhân"));

        DoctorSlot doctorSlot = doctorSlotsService.occupySlot(appoinmentRequestDTO.getSlotId());
        LocalDate slotDate = resolveSlotDate(doctorSlot);
        validateNotInPast(slotDate, doctorSlot.getStartTime());
        Doctor doctor = doctorSlot.getDoctor();
        validateDoctorAllowedForNewBooking(doctor);

        Appoinment appoinment = Appoinment.builder()
                .user(user)
                .doctor(doctor)
                .doctorSlot(doctorSlot)
                .patientName(user.getUsername())
                .patient_id(user.getUser_id())
                .doctorUsername(doctor != null ? doctor.getUsername() : null)
                .email(user.getEmail())
                .phone(user.getPhone())
                .date(slotDate)
                .startTime(doctorSlot.getStartTime())
                .reason(appoinmentRequestDTO.getReason())
                .status(AppointmentStatus.PENDING.name())
                .active(true)
                .build();

        return appoinmentRepository.save(appoinment);
    }

    public Appoinment bookAppointment(BookingRequest bookingRequest) {
        String effectiveSpecialty = bookingRequest.getEffectiveSpecialty();
        log.info("User {} đang đặt lịch với chuyên khoa: {}", bookingRequest.getUsername(), effectiveSpecialty);

        if (bookingRequest.getWeightKg() != null && bookingRequest.getWeightKg() <= 0) {
            throw new RuntimeException("Cân nặng phải lớn hơn 0");
        }

        User user = null;
        if (bookingRequest.getUsername() != null && !bookingRequest.getUsername().isBlank()) {
            user = userRepository.findByUsername(bookingRequest.getUsername().trim()).orElse(null);
        }

        ChildProfile childProfile = null;
        String childPatientName = null;

        if (bookingRequest.getChildProfileId() != null) {
            if (user == null) {
                throw new AccessDeniedException("Vui lòng đăng nhập tài khoản phụ huynh để đặt lịch theo hồ sơ bé");
            }
            childProfile = childProfileRepository.findById(bookingRequest.getChildProfileId())
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé"));
            boolean isAdmin = "ROLE_ADMIN".equalsIgnoreCase(user.getRole());
            if (!isAdmin && (childProfile.getParent() == null
                    || !childProfile.getParent().getUser_id().equals(user.getUser_id()))) {
                throw new AccessDeniedException("Bạn không có quyền đặt lịch cho hồ sơ bé của người khác");
            }
            childPatientName = childProfile.getFullName();
        } else {
            normalizeAndValidateAge(bookingRequest.getPatientAge(), bookingRequest.getPatientAgeMonths());
        }

        LocalTime requestedStartTime = parseStartTime(bookingRequest.getStartTime());
        LocalDate requestedDate = bookingRequest.getDate();
        if (requestedDate != null) {
            validateNotInPast(requestedDate, requestedStartTime);
        }
        if (requestedStartTime != null
                && (requestedStartTime.isBefore(DoctorSlotsService.CLINIC_OPEN_TIME)
                        || !requestedStartTime.isBefore(DoctorSlotsService.CLINIC_CLOSE_TIME))) {
            throw new RuntimeException("Khung giờ khám chỉ được phép từ 07:30 đến 20:00");
        }

        DoctorSlot doctorSlot;
        if (bookingRequest.getSlotId() != null) {
            doctorSlot = doctorSlotsService.occupySlot(bookingRequest.getSlotId());
            if (bookingRequest.getDoctorId() != null) {
                Doctor slotDoc = doctorSlot.getDoctor();
                if (slotDoc == null || !bookingRequest.getDoctorId().equals(slotDoc.getDoctor_id())) {
                    throw new RuntimeException("Khung giờ đã chọn không thuộc bác sĩ đã chọn");
                }
            }
            LocalDate slotDate = resolveSlotDate(doctorSlot);
            if (slotDate != null) {
                validateNotInPast(slotDate, doctorSlot.getStartTime());
            }
            if (doctorSlot.getStartTime() != null && doctorSlot.getEndTime() != null) {
                DoctorSlotsService.validateOperatingHours(doctorSlot.getStartTime(), doctorSlot.getEndTime());
            }
        } else if (requestedDate != null && requestedStartTime != null) {
            doctorSlot = doctorSlotsService
                    .findAndOccupyMatchingSlot(effectiveSpecialty, requestedDate, requestedStartTime)
                    .orElseThrow(() -> new RuntimeException("Không còn khung giờ khám trống phù hợp"));
        } else {
            throw new RuntimeException("Vui lòng chọn khung giờ khám (slotId hoặc ngày và giờ bắt đầu)");
        }

        Doctor doctor = resolveDoctorForBooking(bookingRequest, doctorSlot);
        validateDoctorAllowedForNewBooking(doctor);
        LocalTime startTime = resolveStartTime(bookingRequest, doctorSlot);
        LocalDate date = resolveBookingDate(bookingRequest, doctorSlot);
        validateNotInPast(date, startTime);

        Integer resolvedAge;
        Integer resolvedAgeMonths;
        if (childProfile != null) {
            // Luôn tính tuổi từ ngày sinh trong DB theo ngày khám, bỏ qua tuổi client gửi lên
            resolvedAge = childProfile.getAgeYearsOn(date);
            resolvedAgeMonths = childProfile.getAgeMonthsOn(date);
        } else {
            resolvedAge = bookingRequest.getPatientAge();
            resolvedAgeMonths = bookingRequest.getPatientAgeMonths();
        }
        normalizeAndValidateAge(resolvedAge, resolvedAgeMonths);
        if (resolvedAge == null && resolvedAgeMonths != null) {
            resolvedAge = 0;
        }
        validateAgeMatchesSpecialty(resolvedAge, resolvedAgeMonths, doctor);
        String patientName = (childPatientName != null && (bookingRequest.getPatientName() == null
                || bookingRequest.getPatientName().isBlank()))
                ? childPatientName
                : resolvePatientName(bookingRequest, user);
        String email = resolveEmail(bookingRequest, user);
        String phone = resolvePhone(bookingRequest, user);
        String resolvedReason = bookingRequest.getReason();
        if ((resolvedReason == null || resolvedReason.isBlank())
                && bookingRequest.getSymptoms() != null && !bookingRequest.getSymptoms().isEmpty()) {
            resolvedReason = bookingRequest.getSymptoms().stream()
                    .filter(s -> s != null && !s.isBlank())
                    .map(String::trim)
                    .collect(java.util.stream.Collectors.joining(", "));
        }

        String resolvedAllergies = (bookingRequest.getAllergies() != null && !bookingRequest.getAllergies().isBlank())
                ? bookingRequest.getAllergies().trim()
                : (childProfile != null ? childProfile.getAllergies() : null);
        Double resolvedWeightKg = bookingRequest.getWeightKg() != null
                ? bookingRequest.getWeightKg()
                : (childProfile != null ? childProfile.getWeightKg() : null);

        Map<String, Object> triage = clinicCatalogService.suggestDepartment(
                resolvedAge,
                resolvedAgeMonths,
                bookingRequest.getSymptoms(),
                resolvedReason);
        boolean hasEmergency = Boolean.TRUE.equals(triage.get("hasEmergencyWarning"));
        String emergencySymptomsStr = null;
        Object rawEmergencyList = triage.get("matchedEmergencySymptoms");
        if (rawEmergencyList instanceof List<?> list && !list.isEmpty()) {
            emergencySymptomsStr = list.stream()
                    .map(String::valueOf)
                    .filter(s -> !s.isBlank())
                    .collect(java.util.stream.Collectors.joining(", "));
        }

        Integer nextQueueOrder = computeNextQueueOrder(doctor != null ? doctor.getDoctor_id() : null, date);

        Appoinment appoinment = Appoinment.builder()
                .user(user)
                .childProfile(childProfile)
                .childProfileId(childProfile != null ? childProfile.getId() : null)
                .doctor(doctor)
                .doctorSlot(doctorSlot)
                .patientName(patientName)
                .patientAge(resolvedAge)
                .patientAgeMonths(resolvedAgeMonths)
                .patientAllergies(resolvedAllergies)
                .patientWeightKg(resolvedWeightKg)
                .emergencyWarning(hasEmergency)
                .emergencySymptoms(emergencySymptomsStr)
                .patient_id(user != null ? user.getUser_id() : null)
                .doctorUsername(doctor != null ? doctor.getUsername() : null)
                .email(email)
                .phone(phone)
                .date(date)
                .startTime(startTime)
                .reason(resolvedReason)
                .status(AppointmentStatus.PENDING.name())
                .queueOrder(nextQueueOrder)
                .active(true)
                .build();

        return appoinmentRepository.save(appoinment);
    }

    public Appoinment bookGuestAppointment(BookingRequest bookingRequest) {
        if (bookingRequest == null) {
            throw new RuntimeException("Thông tin đặt lịch không hợp lệ");
        }
        if (bookingRequest.getChildProfileId() != null) {
            throw new AccessDeniedException("Vui lòng đăng nhập tài khoản phụ huynh để đặt lịch theo hồ sơ bé");
        }
        if (bookingRequest.getPatientName() == null || bookingRequest.getPatientName().isBlank()) {
            throw new RuntimeException("Vui lòng nhập họ và tên bệnh nhân");
        }
        String normalizedPhone = ClinicTextUtils.normalizePhoneDigits(bookingRequest.getPhone());
        if (normalizedPhone == null || normalizedPhone.length() < 8) {
            throw new RuntimeException("Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số)");
        }
        bookingRequest.setUsername(null);
        bookingRequest.setPatientName(bookingRequest.getPatientName().trim());
        bookingRequest.setPhone(normalizedPhone);
        Appoinment saved = bookAppointment(bookingRequest);
        if (saved.getEmail() != null && !saved.getEmail().isBlank()) {
            emailService.sendAppointmentConfirmationAsync(
                    saved.getAppoinments_id(),
                    saved.getEmail(),
                    saved.getPatientName(),
                    saved.getDoctorUsername(),
                    saved.getDate(),
                    saved.getStartTime(),
                    false);
        }
        return saved;
    }

    public Appoinment lookupGuestAppointment(Long appointmentId, String phone) {
        if (appointmentId == null) {
            throw new RuntimeException("Vui lòng nhập mã lịch hẹn");
        }
        String normalizedPhone = ClinicTextUtils.normalizePhoneDigits(phone);
        if (normalizedPhone == null || normalizedPhone.isBlank()) {
            throw new RuntimeException("Vui lòng nhập số điện thoại");
        }
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn khớp với số điện thoại và mã lịch hẹn"));
        String storedPhone = ClinicTextUtils.normalizePhoneDigits(appointment.getPhone());
        if (storedPhone == null || !storedPhone.equals(normalizedPhone)) {
            throw new RuntimeException("Không tìm thấy lịch hẹn khớp với số điện thoại và mã lịch hẹn");
        }
        return appointment;
    }

    public List<Appoinment> lookupGuestAppointmentsByPhone(String phone) {
        String normalizedPhone = ClinicTextUtils.normalizePhoneDigits(phone);
        if (normalizedPhone == null || normalizedPhone.length() < 8) {
            throw new RuntimeException("Vui lòng nhập số điện thoại hợp lệ (tối thiểu 8 chữ số)");
        }
        return appoinmentRepository.findAllWithPhoneOrderedDesc().stream()
                .filter(app -> {
                    String stored = ClinicTextUtils.normalizePhoneDigits(app.getPhone());
                    return stored != null && stored.equals(normalizedPhone);
                })
                .toList();
    }

    public Appoinment cancelGuestAppointment(Long appointmentId, String phone) {
        Appoinment appointment = lookupGuestAppointment(appointmentId, phone);
        return cancelAppointment(appointment.getAppoinments_id());
    }

    public Appoinment rescheduleGuestAppointment(Long appointmentId, String phone, Long newSlotId) {
        if (newSlotId == null) {
            throw new RuntimeException("Vui lòng chọn khung giờ khám mới");
        }
        Appoinment appointment = lookupGuestAppointment(appointmentId, phone);
        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        if (currentStatus != AppointmentStatus.PENDING
                && currentStatus != AppointmentStatus.REASSIGNED_PENDING
                && currentStatus != AppointmentStatus.CONFIRMED) {
            throw new RuntimeException("Lịch hẹn hiện tại không thể đổi giờ khám");
        }

        if (appointment.getDoctorSlot_id() != null && appointment.getDoctorSlot_id().equals(newSlotId)) {
            throw new RuntimeException("Khung giờ mới trùng với khung giờ hiện tại");
        }

        DoctorSlot newSlot = doctorSlotsService.occupySlot(newSlotId);
        validateDoctorAllowedForNewBooking(newSlot.getDoctor());
        LocalDate newSlotDate = resolveSlotDate(newSlot);
        validateNotInPast(newSlotDate, newSlot.getStartTime());
        Integer[] effectiveAge = resolveEffectiveAgeForDate(appointment, newSlotDate);
        validateAgeMatchesSpecialty(effectiveAge[0], effectiveAge[1], newSlot.getDoctor());
        appointment.setPatientAge(effectiveAge[0]);
        appointment.setPatientAgeMonths(effectiveAge[1]);

        doctorSlotsService.releaseSlot(appointment.getDoctorSlot());

        appointment.setDoctorSlot(newSlot);
        appointment.setDoctorSlot_id(newSlot.getDoctorSlot_Id());
        if (newSlot.getDoctor() != null) {
            appointment.setDoctor(newSlot.getDoctor());
            appointment.setDoctor_id(newSlot.getDoctor().getDoctor_id());
            appointment.setDoctorUsername(newSlot.getDoctor().getUsername());
        }
        appointment.setDate(newSlotDate);
        appointment.setStartTime(newSlot.getStartTime());
        appointment.setReminderSent(false);

        Appoinment saved = appoinmentRepository.save(appointment);
        if (saved.getEmail() != null && !saved.getEmail().isBlank()) {
            emailService.sendAppointmentConfirmationAsync(
                    saved.getAppoinments_id(),
                    saved.getEmail(),
                    saved.getPatientName(),
                    saved.getDoctorUsername(),
                    saved.getDate(),
                    saved.getStartTime(),
                    true);
        }
        return saved;
    }

    public List<Appoinment> readAppointments(Long patientId) {
        if (patientId == null) {
            log.info("Reading all appointments");
            return appoinmentRepository.findAll();
        }
        log.info("Reading appointments for patient ID: {}", patientId);
        return userRepository.findById(patientId)
                .map(u -> appoinmentRepository.findByUser_Id(u.getUser_id()))
                .orElseGet(() -> appoinmentRepository.findByUser_Id(patientId));
    }

    public List<Appoinment> getAppointmentsForUser(String username, Long userId) {
        log.info("Đang tải danh sách lịch hẹn khám bệnh: {}", username);
        if (username != null && !username.isBlank()) {
            Optional<User> userOpt = userRepository.findByUsername(username);
            if (userOpt.isPresent()) {
                Long targetUserId = userId != null ? userId : userOpt.get().getUser_id();
                List<Appoinment> list = appoinmentRepository.findByUser_Id(targetUserId);
                if (list.isEmpty()) {
                    list = appoinmentRepository.findByPatientName(username);
                }
                return list;
            }
            return appoinmentRepository.findByPatientName(username);
        }

        if (userId != null) {
            return appoinmentRepository.findByUser_Id(userId);
        }

        return appoinmentRepository.findAll();
    }

    public List<Appoinment> getAppointmentsByDoctor(Long doctorId) {
        log.info("Đang tải dữ liệu appointment của bác sĩ ID {}", doctorId);
        if (doctorId == null) {
            return appoinmentRepository.findAll();
        }
        List<Appoinment> list = new java.util.ArrayList<>(appoinmentRepository.findByDoctorId(doctorId));
        if (list.isEmpty()) {
            doctorRepository.findById(doctorId)
                    .ifPresent(d -> list.addAll(appoinmentRepository.findByDoctorUsername(d.getUsername())));
        }
        list.sort(java.util.Comparator
                .comparing(Appoinment::getDate, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing(Appoinment::getQueueOrder, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing(Appoinment::getStartTime, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                .thenComparing(Appoinment::getAppoinments_id, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        return list;
    }

    public Appoinment markNoShowPendingCall(Long doctorId, Long appointmentId) {
        if (doctorId != null && !doctorRepository.existsById(doctorId)) {
            throw new RuntimeException("Không tìm thấy thông tin bác sĩ ID: " + doctorId);
        }
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));
        if (doctorId != null && (appointment.getDoctor() == null
                || !doctorId.equals(appointment.getDoctor().getDoctor_id()))) {
            throw new AccessDeniedException("Lịch hẹn này không thuộc bác sĩ hiện tại");
        }
        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        validateStatusTransition(currentStatus, AppointmentStatus.NO_SHOW_PENDING_CALL);
        appointment.setStatus(AppointmentStatus.NO_SHOW_PENDING_CALL.name());
        appointment.setNoShowNote("Bác sĩ báo vắng mặt, chờ CSKH liên hệ lại");
        return appoinmentRepository.save(appointment);
    }

    public List<Appoinment> getNoShowAppointments() {
        return appoinmentRepository.findAll().stream()
                .filter(a -> AppointmentStatus.NO_SHOW_PENDING_CALL.name().equalsIgnoreCase(a.getStatus())
                        || AppointmentStatus.NO_SHOW_CANCELLED.name().equalsIgnoreCase(a.getStatus()))
                .sorted(java.util.Comparator
                        .comparing((Appoinment a) -> AppointmentStatus.NO_SHOW_PENDING_CALL.name().equalsIgnoreCase(a.getStatus()) ? 0 : 1)
                        .thenComparing(Appoinment::getDate, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                        .thenComparing(Appoinment::getAppoinments_id, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .toList();
    }

    /**
     * Thuật toán hàng đợi FIFO lùi 10 số:
     * Tìm vị trí lượt đang khám (IN_PROGRESS) hoặc đầu hàng đợi hiện tại,
     * chèn bệnh nhân vừa liên hệ được vào vị trí cách 10 lượt (nếu ít hơn 10 người thì đưa xuống cuối).
     */
    public Appoinment requeueNoShowAfter10(Long appointmentId, String staffNote) {
        Appoinment target = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));
        AppointmentStatus currentStatus = parseStatus(target.getStatus());
        if (currentStatus != AppointmentStatus.NO_SHOW_PENDING_CALL) {
            throw new RuntimeException("Chỉ có thể xếp lại hàng đợi cho lịch hẹn đang chờ CSKH gọi lại.");
        }

        Long doctorId = target.getDoctor() != null ? target.getDoctor().getDoctor_id() : target.getDoctor_id();
        LocalDate targetDate = target.getDate();

        List<Appoinment> sameDayActive = new java.util.ArrayList<>(
                (doctorId != null ? appoinmentRepository.findByDoctorId(doctorId) : List.<Appoinment>of()).stream()
                        .filter(a -> Objects.equals(a.getDate(), targetDate))
                        .filter(a -> !Objects.equals(a.getAppoinments_id(), target.getAppoinments_id()))
                        .filter(a -> {
                            String st = a.getStatus();
                            return AppointmentStatus.IN_PROGRESS.name().equalsIgnoreCase(st)
                                    || AppointmentStatus.CONFIRMED.name().equalsIgnoreCase(st)
                                    || AppointmentStatus.PENDING.name().equalsIgnoreCase(st)
                                    || AppointmentStatus.REASSIGNED_PENDING.name().equalsIgnoreCase(st);
                        })
                        .sorted(java.util.Comparator
                                .comparing(Appoinment::getQueueOrder, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                                .thenComparing(Appoinment::getStartTime, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                                .thenComparing(Appoinment::getAppoinments_id, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                        .toList());

        int currentIdx = 0;
        for (int i = 0; i < sameDayActive.size(); i++) {
            if (AppointmentStatus.IN_PROGRESS.name().equalsIgnoreCase(sameDayActive.get(i).getStatus())) {
                currentIdx = i;
                break;
            }
        }

        int insertIdx = Math.min(currentIdx + 10, sameDayActive.size());
        target.setStatus(AppointmentStatus.CONFIRMED.name());
        target.setNoShowNote((staffNote != null && !staffNote.isBlank())
                ? staffNote.trim()
                : "CSKH đã liên hệ được — xếp lại sau 10 số");
        sameDayActive.add(insertIdx, target);

        for (int i = 0; i < sameDayActive.size(); i++) {
            sameDayActive.get(i).setQueueOrder(i + 1);
        }
        appoinmentRepository.saveAll(sameDayActive);
        log.info("Đã xếp lại lịch hẹn #{} vào vị trí #{} (sau {} lượt) trong hàng đợi ngày {}",
                appointmentId, insertIdx + 1, Math.min(10, sameDayActive.size() - 1), targetDate);
        return target;
    }

    public Appoinment cancelNoShow(Long appointmentId, String reason) {
        Appoinment target = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));
        AppointmentStatus currentStatus = parseStatus(target.getStatus());
        validateStatusTransition(currentStatus, AppointmentStatus.NO_SHOW_CANCELLED);
        target.setStatus(AppointmentStatus.NO_SHOW_CANCELLED.name());
        target.setNoShowNote((reason != null && !reason.isBlank())
                ? reason.trim()
                : "Không liên hệ được bệnh nhân — hủy số");
        if (target.getDoctorSlot() != null) {
            doctorSlotsService.releaseSlot(target.getDoctorSlot());
        }
        return appoinmentRepository.save(target);
    }

    private Integer computeNextQueueOrder(Long doctorId, LocalDate date) {
        if (doctorId == null || date == null) {
            return 1;
        }
        int maxOrder = 0;
        for (Appoinment a : appoinmentRepository.findByDoctorId(doctorId)) {
            if (Objects.equals(a.getDate(), date) && a.getQueueOrder() != null && a.getQueueOrder() > maxOrder) {
                maxOrder = a.getQueueOrder();
            }
        }
        return maxOrder + 1;
    }

    public Appoinment confirmAppointment(Long doctorId, Long appointmentId) {
        log.info("Bác sĩ ID {} xác nhận lịch hẹn ID: {}", doctorId, appointmentId);
        if (doctorId != null && !doctorRepository.existsById(doctorId)) {
            throw new RuntimeException("Không tìm thấy thông tin bác sĩ ID: " + doctorId);
        }
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        if (doctorId != null && appointment.getDoctor() != null
                && !doctorId.equals(appointment.getDoctor().getDoctor_id())) {
            throw new RuntimeException("Lịch hẹn này không thuộc bác sĩ hiện tại");
        }

        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        validateStatusTransition(currentStatus, AppointmentStatus.CONFIRMED);

        if (appointment.getDoctorSlot() != null) {
            doctorSlotsService.occupySpecificSlot(appointment.getDoctorSlot());
        }
        if (appointment.getCheckedInAt() == null) {
            appointment.setCheckedInAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE));
        }
        appointment.setStatus(AppointmentStatus.CONFIRMED.name());
        return appoinmentRepository.save(appointment);
    }

    public Appoinment startExam(Long doctorId, Long appointmentId) {
        log.info("Bác sĩ ID {} bắt đầu khám lịch hẹn ID: {}", doctorId, appointmentId);
        if (doctorId != null && !doctorRepository.existsById(doctorId)) {
            throw new RuntimeException("Không tìm thấy thông tin bác sĩ ID: " + doctorId);
        }
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        if (doctorId != null && (appointment.getDoctor() == null
                || !doctorId.equals(appointment.getDoctor().getDoctor_id()))) {
            throw new AccessDeniedException("Lịch hẹn này không thuộc bác sĩ hiện tại");
        }

        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
        if (currentStatus == AppointmentStatus.IN_PROGRESS) {
            if (appointment.getCheckedInAt() == null) {
                appointment.setCheckedInAt(now);
            }
            if (appointment.getExamStartedAt() == null) {
                appointment.setExamStartedAt(now);
            }
            return appoinmentRepository.save(appointment);
        }

        validateStatusTransition(currentStatus, AppointmentStatus.IN_PROGRESS);
        if (appointment.getDoctorSlot() != null) {
            doctorSlotsService.occupySpecificSlot(appointment.getDoctorSlot());
        }
        if (appointment.getCheckedInAt() == null) {
            appointment.setCheckedInAt(now);
        }
        if (appointment.getExamStartedAt() == null) {
            appointment.setExamStartedAt(now);
        }
        appointment.setStatus(AppointmentStatus.IN_PROGRESS.name());
        return appoinmentRepository.save(appointment);
    }

    public Appoinment completeAppointment(Long doctorId, Long appointmentId) {
        log.info("Bác sĩ ID {} hoàn thành khám lịch hẹn ID: {}", doctorId, appointmentId);
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        if (doctorId != null && appointment.getDoctor() != null
                && !doctorId.equals(appointment.getDoctor().getDoctor_id())) {
            throw new RuntimeException("Lịch hẹn này không thuộc bác sĩ hiện tại");
        }

        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        validateStatusTransition(currentStatus, AppointmentStatus.COMPLETED);

        LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
        if (appointment.getCheckedInAt() == null) {
            appointment.setCheckedInAt(now);
        }
        if (appointment.getExamStartedAt() == null) {
            appointment.setExamStartedAt(now);
        }
        appointment.setCompletedAt(now);
        appointment.setStatus(AppointmentStatus.COMPLETED.name());
        doctorSlotsService.releaseSlot(appointment.getDoctorSlot());
        return appoinmentRepository.save(appointment);
    }

    public Appoinment updateAppoinment(AppoinmentRequestDTO appoinmentRequestDTO) {
        log.info("Updating appointment ID: {}", appoinmentRequestDTO.getAppoinmentId());
        if (appoinmentRequestDTO.getAppoinmentId() == null) {
            throw new RuntimeException("Cần cung cấp appoinmentId để cập nhật lịch hẹn");
        }

        Appoinment existingAppointment = appoinmentRepository.findById(appoinmentRequestDTO.getAppoinmentId())
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn"));

        if (appoinmentRequestDTO.getReason() != null) {
            existingAppointment.setReason(appoinmentRequestDTO.getReason());
        }
        if (appoinmentRequestDTO.getStatus() != null) {
            AppointmentStatus currentStatus = parseStatus(existingAppointment.getStatus());
            AppointmentStatus targetStatus = parseStatus(appoinmentRequestDTO.getStatus());
            validateStatusTransition(currentStatus, targetStatus);
            existingAppointment.setStatus(targetStatus.name());
            LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
            if (targetStatus == AppointmentStatus.COMPLETED || targetStatus == AppointmentStatus.CANCELLED) {
                if (targetStatus == AppointmentStatus.COMPLETED) {
                    if (existingAppointment.getCheckedInAt() == null) existingAppointment.setCheckedInAt(now);
                    if (existingAppointment.getExamStartedAt() == null) existingAppointment.setExamStartedAt(now);
                    existingAppointment.setCompletedAt(now);
                }
                doctorSlotsService.releaseSlot(existingAppointment.getDoctorSlot());
            } else if ((targetStatus == AppointmentStatus.CONFIRMED || targetStatus == AppointmentStatus.IN_PROGRESS)
                    && existingAppointment.getDoctorSlot() != null) {
                doctorSlotsService.occupySpecificSlot(existingAppointment.getDoctorSlot());
                if (existingAppointment.getCheckedInAt() == null) existingAppointment.setCheckedInAt(now);
                if (targetStatus == AppointmentStatus.IN_PROGRESS && existingAppointment.getExamStartedAt() == null) {
                    existingAppointment.setExamStartedAt(now);
                }
            }
        }
        if (appoinmentRequestDTO.getWorkDate() != null) {
            LocalTime targetTime = appoinmentRequestDTO.getStartTime() != null
                    ? appoinmentRequestDTO.getStartTime()
                    : (appoinmentRequestDTO.getStarTime() != null
                            ? appoinmentRequestDTO.getStarTime()
                            : existingAppointment.getStartTime());
            validateNotInPast(appoinmentRequestDTO.getWorkDate(), targetTime);
            existingAppointment.setDate(appoinmentRequestDTO.getWorkDate());
        }
        if (appoinmentRequestDTO.getStartTime() != null) {
            validateNotInPast(existingAppointment.getDate(), appoinmentRequestDTO.getStartTime());
            existingAppointment.setStartTime(appoinmentRequestDTO.getStartTime());
        } else if (appoinmentRequestDTO.getStarTime() != null) {
            validateNotInPast(existingAppointment.getDate(), appoinmentRequestDTO.getStarTime());
            existingAppointment.setStartTime(appoinmentRequestDTO.getStarTime());
        }

        if (appoinmentRequestDTO.getSlotId() != null
                && !appoinmentRequestDTO.getSlotId().equals(existingAppointment.getDoctorSlot_id())) {
            DoctorSlot newSlot = doctorSlotsService.occupySlot(appoinmentRequestDTO.getSlotId());
            validateDoctorAllowedForNewBooking(newSlot.getDoctor());
            LocalDate newSlotDate = resolveSlotDate(newSlot);
            validateNotInPast(newSlotDate, newSlot.getStartTime());
            Integer[] effectiveAge = resolveEffectiveAgeForDate(existingAppointment, newSlotDate);
            validateAgeMatchesSpecialty(effectiveAge[0], effectiveAge[1], newSlot.getDoctor());
            existingAppointment.setPatientAge(effectiveAge[0]);
            existingAppointment.setPatientAgeMonths(effectiveAge[1]);
            doctorSlotsService.releaseSlot(existingAppointment.getDoctorSlot());

            existingAppointment.setDoctorSlot(newSlot);
            existingAppointment.setDoctor(newSlot.getDoctor());
            existingAppointment.setDoctorUsername(
                    newSlot.getDoctor() != null ? newSlot.getDoctor().getUsername() : existingAppointment.getDoctorUsername());
            existingAppointment.setDate(newSlotDate);
            existingAppointment.setStartTime(newSlot.getStartTime());
        }

        return appoinmentRepository.save(existingAppointment);
    }

    public Appoinment cancelAppointment(Long appointmentId) {
        log.info("Cancelling appointment ID: {}", appointmentId);
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        validateStatusTransition(currentStatus, AppointmentStatus.CANCELLED);

        appointment.setStatus(AppointmentStatus.CANCELLED.name());
        doctorSlotsService.releaseSlot(appointment.getDoctorSlot());

        return appoinmentRepository.save(appointment);
    }

    public Appoinment deleteAppointment(Long appointmentId) {
        log.info("Deleting appointment ID: {}", appointmentId);
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        doctorSlotsService.releaseSlot(appointment.getDoctorSlot());
        appoinmentRepository.delete(appointment);
        return appointment;
    }

    public List<Appoinment> rejectAndReassignAppointment(Long doctorId, Long appointmentId) {
        log.info("Bác sĩ ID {} yêu cầu từ chối và chuyển giao lịch hẹn ID: {}", doctorId, appointmentId);

        Doctor doctor = doctorRepository.findById(doctorId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin bác sĩ ID: " + doctorId));

        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        if (appointment.getDoctor() == null || !doctorId.equals(appointment.getDoctor().getDoctor_id())) {
            throw new AccessDeniedException("Lịch hẹn này không thuộc bác sĩ hiện tại");
        }

        AppointmentStatus currentStatus = parseStatus(appointment.getStatus());
        validateStatusTransition(currentStatus, AppointmentStatus.REASSIGNED_PENDING);

        List<DoctorSlot> replacementSlots = doctorSlotsService.findAvailableReplacementSlots(
                doctorId,
                doctor.getSpecialty(),
                appointment.getDate());

        if (replacementSlots.isEmpty()) {
            log.warn("Không tìm thấy bác sĩ thay thế cùng chuyên khoa {} trong ngày {}",
                    doctor.getSpecialty(), appointment.getDate());
            doctorSlotsService.releaseSlot(appointment.getDoctorSlot());
            appointment.setStatus(AppointmentStatus.REJECTED_NO_DOCTOR_AVAILABLE.name());
            return List.of(appoinmentRepository.save(appointment));
        }

        DoctorSlot newSlot = replacementSlots.get(0);
        Doctor newDoctor = newSlot.getDoctor();

        doctorSlotsService.releaseSlot(appointment.getDoctorSlot());
        doctorSlotsService.occupySpecificSlot(newSlot);

        appointment.setDoctor(newDoctor);
        appointment.setDoctorUsername(newDoctor != null ? newDoctor.getUsername() : null);
        appointment.setDoctorSlot(newSlot);
        if (newSlot.getStartTime() != null) {
            appointment.setStartTime(newSlot.getStartTime());
        }
        appointment.setStatus(AppointmentStatus.REASSIGNED_PENDING.name());

        Appoinment savedAppointment = appoinmentRepository.save(appointment);
        log.info("Lịch hẹn ID {} đã được chuyển thành công sang Bác sĩ {} (ID: {})",
                appointmentId,
                newDoctor != null ? newDoctor.getUsername() : "N/A",
                newDoctor != null ? newDoctor.getDoctor_id() : null);

        return List.of(savedAppointment);
    }

    private Doctor resolveDoctorForBooking(BookingRequest request, DoctorSlot slot) {
        if (slot != null && slot.getDoctor() != null) {
            return slot.getDoctor();
        }
        if (request.getDoctorId() != null) {
            return doctorRepository.findById(request.getDoctorId()).orElse(null);
        }
        if (request.getSpecialty() != null && !request.getSpecialty().isBlank()) {
            return doctorRepository.findBySpecialty(request.getSpecialty()).orElse(null);
        }
        return null;
    }

    private LocalTime resolveStartTime(BookingRequest request, DoctorSlot slot) {
        if (slot != null && slot.getStartTime() != null) {
            return slot.getStartTime();
        }
        return parseStartTime(request.getStartTime());
    }

    private LocalTime parseStartTime(String rawStartTime) {
        if (rawStartTime == null || rawStartTime.isBlank()) {
            return null;
        }
        try {
            String st = rawStartTime.trim();
            if (st.contains(" - ")) {
                st = st.split(" - ")[0].trim();
            }
            if (st.length() == 5) {
                st += ":00";
            }
            return LocalTime.parse(st);
        } catch (Exception ignored) {
            return null;
        }
    }

    private LocalDate resolveBookingDate(BookingRequest request, DoctorSlot slot) {
        if (slot != null) {
            LocalDate slotDate = resolveSlotDate(slot);
            if (slotDate != null) {
                return slotDate;
            }
        }
        if (request.getDate() != null) {
            return request.getDate();
        }
        return LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
    }

    public void verifyAppointmentAccess(Long appointmentId, Authentication authentication) {
        SecurityHelper.requireAuthenticated(authentication);
        if (SecurityHelper.isAdmin(authentication)) {
            return;
        }
        Appoinment appointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        String currentUsername = authentication.getName();
        boolean isOwner = appointment.getUser() != null
                && currentUsername.equalsIgnoreCase(appointment.getUser().getUsername());
        boolean isAssignedDoctor = appointment.getDoctor() != null
                && currentUsername.equalsIgnoreCase(appointment.getDoctor().getUsername());

        if (!isOwner && !isAssignedDoctor) {
            throw new AccessDeniedException("Bạn không có quyền truy cập hoặc thao tác trên lịch hẹn này");
        }
    }

    private Integer[] resolveEffectiveAgeForDate(Appoinment appointment, LocalDate targetDate) {
        Long childId = appointment.getChildProfileId();
        if (childId != null) {
            Optional<LocalDate> dobOpt = childProfileRepository.findDateOfBirthById(childId);
            if (dobOpt.isPresent()) {
                LocalDate dob = dobOpt.get();
                return new Integer[] {
                        ChildProfile.calculateAgeYears(dob, targetDate),
                        ChildProfile.calculateAgeMonths(dob, targetDate)
                };
            }
        }
        return new Integer[] { appointment.getPatientAge(), appointment.getPatientAgeMonths() };
    }

    private void normalizeAndValidateAge(Integer age, Integer ageMonths) {
        if (age != null && (age < 0 || age > 150)) {
            throw new RuntimeException("Tuổi bệnh nhân không hợp lệ (0 - 150)");
        }
        if (ageMonths != null && (ageMonths < 0 || ageMonths > 11)) {
            throw new RuntimeException("Số tháng tuổi không hợp lệ (0 - 11 tháng)");
        }
        if (age != null && age > 0 && ageMonths != null && ageMonths > 0) {
            throw new RuntimeException("Chỉ nhập số tháng tuổi cho trẻ dưới 1 tuổi (tuổi = 0)");
        }
    }

    private void validateAgeMatchesSpecialty(Integer patientAge, Integer patientAgeMonths, Doctor doctor) {
        if (doctor == null || (patientAge == null && patientAgeMonths == null)) {
            return;
        }
        boolean isChild = (patientAgeMonths != null && (patientAge == null || patientAge == 0))
                || (patientAge != null && patientAge < 16);
        String spec = doctor.getSpecialty() != null ? doctor.getSpecialty().trim().toLowerCase() : "";
        if (isChild && !spec.equals("nhi")) {
            throw new RuntimeException(
                    "Bệnh nhân dưới 16 tuổi phải đặt khám tại khoa Nhi, không thể đặt bác sĩ khoa Nội tổng quát.");
        }
        if (!isChild && !spec.equals("nội tổng quát")) {
            throw new RuntimeException(
                    "Bệnh nhân từ 16 tuổi trở lên phải đặt khám tại khoa Nội tổng quát, không thể đặt bác sĩ khoa Nhi.");
        }
    }

    private void validateDoctorAllowedForNewBooking(Doctor doctor) {
        if (doctor != null && (!doctor.isActive() || !ClinicSpecialty.isAllowed(doctor.getSpecialty()))) {
            throw new RuntimeException(
                    "Bác sĩ thuộc chuyên khoa tạm ngưng tiếp nhận đặt lịch mới. Vui lòng chọn khoa Nội tổng quát hoặc Nhi.");
        }
    }

    private void validateNotInPast(LocalDate date, LocalTime startTime) {
        if (date == null) {
            throw new RuntimeException("Ngày khám không được để trống");
        }
        LocalDate today = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
        LocalTime now = LocalTime.now(ClinicTimeConstants.CLINIC_ZONE);
        if (date.isBefore(today)) {
            throw new RuntimeException("Không thể đặt lịch hoặc chọn ngày trong quá khứ");
        }
        if (date.isEqual(today) && startTime != null && !startTime.isAfter(now)) {
            throw new RuntimeException("Không thể đặt lịch vào khung giờ đã qua trong ngày (giờ Việt Nam)");
        }
    }

    private AppointmentStatus parseStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new RuntimeException("Trạng thái lịch hẹn không hợp lệ");
        }
        try {
            return AppointmentStatus.valueOf(rawStatus.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new RuntimeException("Trạng thái lịch hẹn không hợp lệ: " + rawStatus);
        }
    }

    private void validateStatusTransition(AppointmentStatus current, AppointmentStatus next) {
        Set<AppointmentStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, EnumSet.noneOf(AppointmentStatus.class));
        if (!allowed.contains(next)) {
            throw new RuntimeException(
                    "Không thể chuyển trạng thái lịch hẹn từ " + current.name() + " sang " + next.name());
        }
    }

    private LocalDate resolveSlotDate(DoctorSlot slot) {
        return slot.getWorkDate() != null ? slot.getWorkDate() : slot.getDate();
    }

    private String resolvePatientName(BookingRequest request, User user) {
        if (request.getPatientName() != null && !request.getPatientName().isBlank()) {
            return request.getPatientName();
        }
        if (user != null) {
            return user.getFull_name() != null ? user.getFull_name() : user.getUsername();
        }
        return request.getUsername();
    }

    private String resolveEmail(BookingRequest request, User user) {
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            return request.getEmail();
        }
        return user != null ? user.getEmail() : null;
    }

    private String resolvePhone(BookingRequest request, User user) {
        if (request.getPhone() != null && !request.getPhone().isBlank()) {
            String digits = ClinicTextUtils.normalizePhoneDigits(request.getPhone());
            if (digits != null) {
                return digits;
            }
        }
        return user != null ? user.getPhone() : null;
    }
}
