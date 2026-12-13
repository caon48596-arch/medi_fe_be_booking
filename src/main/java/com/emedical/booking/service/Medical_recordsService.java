package com.emedical.booking.service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import com.emedical.booking.dto.Medical_recorDTO.Medical_recordReponse;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.ChildProfile;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.PatientHealthMetric;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.PatientHealthMetricRepository;
import com.emedical.booking.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class Medical_recordsService {

    public static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static final String ALLERGY_WARNING_DISCLAIMER =
            "Cảnh báo dị ứng thuốc chỉ mang tính hỗ trợ, KHÔNG thay thế việc bác sĩ kiểm tra lâm sàng và tiền sử dị ứng thực tế của bệnh nhân.";

    private static final Set<String> NON_ALLERGY_TOKENS = Set.of(
            "khong",
            "khong co",
            "khong ghi nhan",
            "khong co tien su di ung",
            "khong di ung",
            "khong co di ung",
            "chua ro di ung",
            "khong biet",
            "chua ro",
            "none",
            "no",
            "na",
            "-");

    private final Medical_recordsRepository medical_recordsRepository;
    private final UserRepository userRepository;
    private final AppoinmentRepository appoinmentRepository;
    private final DoctorRepository doctorRepository;
    private final ChildProfileRepository childProfileRepository;
    private final PatientHealthMetricRepository patientHealthMetricRepository;
    private final ObjectMapper objectMapper;

    public Medical_records createMedical(Medical_recordReponse medical_recordReponse) {
        return createMedical(medical_recordReponse, null, true);
    }

    public Medical_records createMedical(
            Medical_recordReponse medical_recordReponse,
            String actorUsername,
            boolean isAdmin) {
        Long appointmentId = medical_recordReponse != null ? medical_recordReponse.getEffectiveAppointmentId() : null;
        if (appointmentId == null) {
            throw new RuntimeException("Phiếu khám bắt buộc phải gắn với mã lịch hẹn (appointmentId)");
        }
        log.info("Creating medical record for appointment ID: {}", appointmentId);

        Appoinment linkedAppointment = appoinmentRepository.findById(appointmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));

        if (medical_recordsRepository.findByAppointmentId(appointmentId).isPresent()) {
            throw new RuntimeException(
                    "Lịch hẹn #" + appointmentId + " đã có phiếu khám. Mỗi lịch hẹn chỉ được lập 1 phiếu khám.");
        }

        if (!isAdmin) {
            Doctor currentDoctor = doctorRepository.findByUsername(actorUsername)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + actorUsername));
            if (linkedAppointment.getDoctor() == null
                    || !currentDoctor.getDoctor_id().equals(linkedAppointment.getDoctor().getDoctor_id())) {
                throw new AccessDeniedException("Bác sĩ chỉ được lập phiếu khám cho lịch hẹn của mình");
            }
        }

        LocalDate examDate = linkedAppointment.getDate() != null
                ? linkedAppointment.getDate()
                : LocalDate.now(CLINIC_ZONE);
        validateFollowUpDate(medical_recordReponse.getFollowUpDate(), examDate);
        validateFees(medical_recordReponse.getExamFee(), medical_recordReponse.getMedicineFee());

        Long patientId = medical_recordReponse.getPatient_id();
        if (patientId == null) {
            patientId = linkedAppointment.getUser() != null
                    ? linkedAppointment.getUser().getUser_id()
                    : linkedAppointment.getPatient_id();
        }

        User patient = null;
        if (patientId != null) {
            patient = userRepository.findById(patientId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin bệnh nhân"));
        } else {
            patient = linkedAppointment.getUser();
        }

        String patientName = medical_recordReponse.getUsername();
        if ((patientName == null || patientName.isBlank()) && linkedAppointment.getPatientName() != null
                && !linkedAppointment.getPatientName().isBlank()) {
            patientName = linkedAppointment.getPatientName();
        } else if ((patientName == null || patientName.isBlank()) && patient != null) {
            patientName = patient.getFull_name() != null ? patient.getFull_name() : patient.getUsername();
        }

        Long doctorId = medical_recordReponse.getDoctorId();
        String doctorName = medical_recordReponse.getDoctorUsername();
        if (linkedAppointment.getDoctor() != null) {
            if (doctorId == null) {
                doctorId = linkedAppointment.getDoctor().getDoctor_id();
            }
            if (doctorName == null || doctorName.isBlank()) {
                doctorName = linkedAppointment.getDoctor().getUsername();
            }
        } else if (doctorId != null && (doctorName == null || doctorName.isBlank())) {
            doctorName = doctorRepository.findById(doctorId).map(Doctor::getUsername).orElse(doctorName);
        }

        String resolvedAllergies = resolveAppointmentAllergies(linkedAppointment);
        Double resolvedWeightKg = medical_recordReponse.getPatientWeightKg() != null
                ? medical_recordReponse.getPatientWeightKg()
                : resolveAppointmentWeight(linkedAppointment);
        String resolvedDepartment = linkedAppointment.getDoctor() != null
                ? linkedAppointment.getDoctor().getSpecialty()
                : null;
        String resolvedRecordStatus = normalizeRecordStatus(medical_recordReponse.getRecordStatus());
        String effectivePrescription = resolveEffectivePrescriptionText(
                medical_recordReponse.getPrescription(),
                medical_recordReponse.getPrescriptionItemsJson());
        String allergyCheckText = combinePrescriptionAndStructuredNames(
                effectivePrescription,
                medical_recordReponse.getPrescriptionItemsJson());

        AllergyCheckResult allergyCheck = evaluateAllergyConflict(
                resolvedAllergies,
                allergyCheckText,
                medical_recordReponse.getConfirmAllergyOverride());

        Medical_records medical_records = Medical_records.builder()
                .appoinment(linkedAppointment)
                .patient_id(patientId)
                .patientName(patientName)
                .doctor_id(doctorId)
                .doctorName(doctorName)
                .departmentName(resolvedDepartment)
                .recordStatus(resolvedRecordStatus)
                .reason(medical_recordReponse.getReason() != null && !medical_recordReponse.getReason().isBlank()
                        ? medical_recordReponse.getReason()
                        : linkedAppointment.getReason())
                .diagnosis(medical_recordReponse.getDiagnosis())
                .treatment(medical_recordReponse.getTreatment())
                .prescription(effectivePrescription)
                .note(medical_recordReponse.getNote())
                .examDate(examDate)
                .followUpDate(medical_recordReponse.getFollowUpDate())
                .examFee(medical_recordReponse.getExamFee())
                .medicineFee(medical_recordReponse.getMedicineFee())
                .patientAllergies(resolvedAllergies)
                .patientAge(linkedAppointment.getPatientAge())
                .patientAgeMonths(linkedAppointment.getPatientAgeMonths())
                .patientWeightKg(resolvedWeightKg)
                .vitalBpSystolic(medical_recordReponse.getVitalBpSystolic())
                .vitalBpDiastolic(medical_recordReponse.getVitalBpDiastolic())
                .vitalHeartRate(medical_recordReponse.getVitalHeartRate())
                .vitalTemperature(medical_recordReponse.getVitalTemperature())
                .vitalBloodSugar(medical_recordReponse.getVitalBloodSugar())
                .vitalBloodSugarUnit(medical_recordReponse.getVitalBloodSugarUnit())
                .vitalHeightCm(medical_recordReponse.getVitalHeightCm())
                .icdCode(medical_recordReponse.getIcdCode())
                .secondaryDiagnosis(medical_recordReponse.getSecondaryDiagnosis())
                .clinicalNotes(medical_recordReponse.getClinicalNotes())
                .paraclinicalOrders(medical_recordReponse.getParaclinicalOrders())
                .prescriptionSource(medical_recordReponse.getPrescriptionSource())
                .prescriptionItemsJson(medical_recordReponse.getPrescriptionItemsJson())
                .disposition(medical_recordReponse.getDisposition())
                .followUpNote(medical_recordReponse.getFollowUpNote())
                .allergyWarningConfirmed(allergyCheck.confirmed())
                .allergyWarningNote(allergyCheck.note())
                .created_at(LocalDate.now(CLINIC_ZONE).toString())
                .build();

        Medical_records saved = medical_recordsRepository.save(medical_records);
        syncVitalsIfRequested(patient, saved, medical_recordReponse);
        return saved;
    }

    public List<Medical_records> readMedicalRecords(Long medicalRecordId) {
        if (medicalRecordId != null) {
            log.info("Reading medical record ID: {}", medicalRecordId);
            return medical_recordsRepository
                    .findById(medicalRecordId)
                    .map(Collections::singletonList)
                    .orElse(Collections.emptyList());
        }
        log.info("Reading all medical records");
        return medical_recordsRepository.findAll();
    }

    public List<Medical_records> readMedical_records(Medical_recordReponse medical_recordReponse) {
        return readMedicalRecords(medical_recordReponse != null ? medical_recordReponse.getMedical_recordId() : null);
    }

    public Medical_records getMedicalRecordById(Long id, String username, boolean isAdmin, boolean isDoctor) {
        Medical_records record = medical_recordsRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Hồ sơ bệnh án không tồn tại"));
        verifyReadAccess(record, username, isAdmin, isDoctor);
        return record;
    }

    public Medical_records getMedicalRecordByAppointmentId(
            Long appointmentId,
            String username,
            boolean isAdmin,
            boolean isDoctor) {
        Medical_records record = medical_recordsRepository.findByAppointmentId(appointmentId)
                .orElseThrow(() -> new RuntimeException("Lịch hẹn #" + appointmentId + " chưa có phiếu khám"));
        verifyReadAccess(record, username, isAdmin, isDoctor);
        return record;
    }

    public Medical_records updatMedical_records(Medical_recordReponse medical_recordReponse) {
        log.info("Updating medical record ID: {}", medical_recordReponse.getMedical_recordId());
        Medical_records medical_records = medical_recordsRepository
                .findById(medical_recordReponse.getMedical_recordId())
                .orElseThrow(() -> new RuntimeException("Hồ sơ bệnh án không tồn tại"));

        LocalDate examDate = medical_records.getExamDate();
        if (examDate == null && medical_records.getAppoinment() != null) {
            examDate = medical_records.getAppoinment().getDate();
        }
        if (examDate == null) {
            examDate = LocalDate.now(CLINIC_ZONE);
        }

        if (medical_recordReponse.getFollowUpDate() != null) {
            validateFollowUpDate(medical_recordReponse.getFollowUpDate(), examDate);
            if (!medical_recordReponse.getFollowUpDate().equals(medical_records.getFollowUpDate())) {
                medical_records.setFollowUpReminderSent(false);
                medical_records.setFollowUpReminderSentAt(null);
            }
            medical_records.setFollowUpDate(medical_recordReponse.getFollowUpDate());
        }
        validateFees(medical_recordReponse.getExamFee(), medical_recordReponse.getMedicineFee());
        if (medical_recordReponse.getExamFee() != null) {
            medical_records.setExamFee(medical_recordReponse.getExamFee());
        }
        if (medical_recordReponse.getMedicineFee() != null) {
            medical_records.setMedicineFee(medical_recordReponse.getMedicineFee());
        }

        String allergies = medical_records.getPatientAllergies();
        if ((allergies == null || allergies.isBlank()) && medical_records.getAppoinment() != null) {
            allergies = resolveAppointmentAllergies(medical_records.getAppoinment());
            medical_records.setPatientAllergies(allergies);
        }
        if (medical_recordReponse.getPrescription() != null || medical_recordReponse.getPrescriptionItemsJson() != null) {
            String itemsJson = medical_recordReponse.getPrescriptionItemsJson() != null
                    ? medical_recordReponse.getPrescriptionItemsJson()
                    : medical_records.getPrescriptionItemsJson();
            String effectivePrescription = resolveEffectivePrescriptionText(
                    medical_recordReponse.getPrescription() != null
                            ? medical_recordReponse.getPrescription()
                            : medical_records.getPrescription(),
                    itemsJson);
            String allergyCheckText = combinePrescriptionAndStructuredNames(effectivePrescription, itemsJson);
            AllergyCheckResult allergyCheck = evaluateAllergyConflict(
                    allergies,
                    allergyCheckText,
                    medical_recordReponse.getConfirmAllergyOverride());
            medical_records.setPrescription(effectivePrescription);
            if (medical_recordReponse.getPrescriptionItemsJson() != null) {
                medical_records.setPrescriptionItemsJson(medical_recordReponse.getPrescriptionItemsJson());
            }
            medical_records.setAllergyWarningConfirmed(allergyCheck.confirmed());
            medical_records.setAllergyWarningNote(allergyCheck.note());
        }

        if (medical_recordReponse.getRecordStatus() != null) {
            medical_records.setRecordStatus(normalizeRecordStatus(medical_recordReponse.getRecordStatus()));
        }
        if (medical_recordReponse.getPatientWeightKg() != null) medical_records.setPatientWeightKg(medical_recordReponse.getPatientWeightKg());
        if (medical_recordReponse.getVitalBpSystolic() != null) medical_records.setVitalBpSystolic(medical_recordReponse.getVitalBpSystolic());
        if (medical_recordReponse.getVitalBpDiastolic() != null) medical_records.setVitalBpDiastolic(medical_recordReponse.getVitalBpDiastolic());
        if (medical_recordReponse.getVitalHeartRate() != null) medical_records.setVitalHeartRate(medical_recordReponse.getVitalHeartRate());
        if (medical_recordReponse.getVitalTemperature() != null) medical_records.setVitalTemperature(medical_recordReponse.getVitalTemperature());
        if (medical_recordReponse.getVitalBloodSugar() != null) medical_records.setVitalBloodSugar(medical_recordReponse.getVitalBloodSugar());
        if (medical_recordReponse.getVitalBloodSugarUnit() != null) medical_records.setVitalBloodSugarUnit(medical_recordReponse.getVitalBloodSugarUnit());
        if (medical_recordReponse.getVitalHeightCm() != null) medical_records.setVitalHeightCm(medical_recordReponse.getVitalHeightCm());
        if (medical_recordReponse.getIcdCode() != null) medical_records.setIcdCode(medical_recordReponse.getIcdCode());
        if (medical_recordReponse.getSecondaryDiagnosis() != null) medical_records.setSecondaryDiagnosis(medical_recordReponse.getSecondaryDiagnosis());
        if (medical_recordReponse.getClinicalNotes() != null) medical_records.setClinicalNotes(medical_recordReponse.getClinicalNotes());
        if (medical_recordReponse.getParaclinicalOrders() != null) medical_records.setParaclinicalOrders(medical_recordReponse.getParaclinicalOrders());
        if (medical_recordReponse.getPrescriptionSource() != null) medical_records.setPrescriptionSource(medical_recordReponse.getPrescriptionSource());
        if (medical_recordReponse.getDisposition() != null) medical_records.setDisposition(medical_recordReponse.getDisposition());
        if (medical_recordReponse.getFollowUpNote() != null) medical_records.setFollowUpNote(medical_recordReponse.getFollowUpNote());

        if (medical_recordReponse.getDiagnosis() != null) medical_records.setDiagnosis(medical_recordReponse.getDiagnosis());
        if (medical_recordReponse.getNote() != null) medical_records.setNote(medical_recordReponse.getNote());
        if (medical_recordReponse.getTreatment() != null) medical_records.setTreatment(medical_recordReponse.getTreatment());
        if (medical_recordReponse.getReason() != null) medical_records.setReason(medical_recordReponse.getReason());
        if (medical_recordReponse.getPatient_id() != null) medical_records.setPatient_id(medical_recordReponse.getPatient_id());
        if (medical_recordReponse.getUsername() != null) medical_records.setPatientName(medical_recordReponse.getUsername());
        if (medical_recordReponse.getDoctorId() != null) medical_records.setDoctor_id(medical_recordReponse.getDoctorId());
        if (medical_recordReponse.getDoctorUsername() != null) medical_records.setDoctorName(medical_recordReponse.getDoctorUsername());

        Medical_records saved = medical_recordsRepository.save(medical_records);
        User linkedUser = medical_records.getAppoinment() != null ? medical_records.getAppoinment().getUser() : null;
        if (linkedUser == null && medical_records.getPatient_id() != null) {
            linkedUser = userRepository.findById(medical_records.getPatient_id()).orElse(null);
        }
        syncVitalsIfRequested(linkedUser, saved, medical_recordReponse);
        return saved;
    }

    public Medical_records deleteMedicalRecord(Long medicalRecordId) {
        log.info("Deleting medical record ID: {}", medicalRecordId);
        Medical_records medical_records = medical_recordsRepository
                .findById(medicalRecordId)
                .orElseThrow(() -> new RuntimeException("Hồ sơ bệnh án không tồn tại"));

        medical_recordsRepository.delete(medical_records);
        return medical_records;
    }

    public Medical_records deleteMedical_records(Medical_recordReponse medical_RecordReponse) {
        return deleteMedicalRecord(medical_RecordReponse != null ? medical_RecordReponse.getMedical_recordId() : null);
    }

    public List<Medical_records> readMedicalRecordsForDoctor(String doctorUsername, Long medicalRecordId) {
        Doctor doctor = doctorRepository.findByUsername(doctorUsername)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + doctorUsername));
        if (medicalRecordId != null) {
            Medical_records record = medical_recordsRepository.findById(medicalRecordId)
                    .orElseThrow(() -> new RuntimeException("Hồ sơ bệnh án không tồn tại"));
            if (!isOwnedByDoctor(record, doctor)) {
                throw new AccessDeniedException("Bạn không có quyền xem hồ sơ bệnh án của bác sĩ khác");
            }
            return Collections.singletonList(record);
        }
        return medical_recordsRepository.findByDoctorId(doctor.getDoctor_id());
    }

    public List<Medical_records> readMedicalRecordsForPatient(String patientUsername, Long medicalRecordId) {
        User patient = userRepository.findByUsername(patientUsername)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bệnh nhân: " + patientUsername));
        if (medicalRecordId != null) {
            Medical_records record = medical_recordsRepository.findById(medicalRecordId)
                    .orElseThrow(() -> new RuntimeException("Hồ sơ bệnh án không tồn tại"));
            if (!isOwnedByPatient(record, patient)) {
                throw new AccessDeniedException("Bạn không có quyền xem hồ sơ bệnh án của bệnh nhân khác");
            }
            return Collections.singletonList(record);
        }
        return medical_recordsRepository.findByPatientOrAppointmentUserId(patient.getUser_id());
    }

    public void verifyDoctorOwnership(Long medicalRecordId, String doctorUsername) {
        Doctor doctor = doctorRepository.findByUsername(doctorUsername)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + doctorUsername));
        Medical_records record = medical_recordsRepository.findById(medicalRecordId)
                .orElseThrow(() -> new RuntimeException("Hồ sơ bệnh án không tồn tại"));
        if (!isOwnedByDoctor(record, doctor)) {
            throw new AccessDeniedException("Bạn không có quyền chỉnh sửa hoặc xóa hồ sơ bệnh án của bác sĩ khác");
        }
    }

    public List<Medical_records> getPatientHistory(
            Long appointmentId,
            Long patientId,
            Long childProfileId,
            LocalDate from,
            LocalDate to,
            String department,
            String actorUsername,
            boolean isAdmin,
            boolean isDoctor) {
        Appoinment anchorApp = null;
        if (appointmentId != null) {
            anchorApp = appoinmentRepository.findById(appointmentId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy lịch hẹn ID: " + appointmentId));
        }

        Long effectiveChildId = childProfileId != null
                ? childProfileId
                : (anchorApp != null ? anchorApp.getChildProfileId() : null);
        Long effectivePatientId = patientId != null
                ? patientId
                : (anchorApp != null
                        ? (anchorApp.getUser() != null ? anchorApp.getUser().getUser_id() : anchorApp.getPatient_id())
                        : null);

        if (!isAdmin) {
            if (isDoctor) {
                Doctor currentDoctor = doctorRepository.findByUsername(actorUsername)
                        .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + actorUsername));
                if (anchorApp != null) {
                    if (anchorApp.getDoctor() == null
                            || !currentDoctor.getDoctor_id().equals(anchorApp.getDoctor().getDoctor_id())) {
                        throw new AccessDeniedException("Bác sĩ chỉ được xem lịch sử của bệnh nhân có lịch hẹn với mình");
                    }
                } else if (effectiveChildId != null) {
                    if (!appoinmentRepository.existsByDoctorIdAndChildProfileId(currentDoctor.getDoctor_id(), effectiveChildId)) {
                        throw new AccessDeniedException("Bác sĩ chỉ được xem lịch sử khám của bé có lịch hẹn với mình");
                    }
                } else if (effectivePatientId != null) {
                    if (!appoinmentRepository.existsByDoctorIdAndPatientUserId(currentDoctor.getDoctor_id(), effectivePatientId)) {
                        throw new AccessDeniedException("Bác sĩ chỉ được xem lịch sử khám của bệnh nhân có lịch hẹn với mình");
                    }
                } else {
                    throw new RuntimeException("Vui lòng cung cấp appointmentId, childProfileId hoặc patientId");
                }
            } else {
                User currentUser = userRepository.findByUsername(actorUsername)
                        .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bệnh nhân: " + actorUsername));
                if (anchorApp != null) {
                    Long appUserId = anchorApp.getUser() != null ? anchorApp.getUser().getUser_id() : anchorApp.getPatient_id();
                    if (appUserId == null || !currentUser.getUser_id().equals(appUserId)) {
                        throw new AccessDeniedException("Bạn không có quyền xem lịch sử khám của người khác");
                    }
                } else if (effectiveChildId != null) {
                    ChildProfile child = childProfileRepository.findById(effectiveChildId)
                            .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + effectiveChildId));
                    if (!currentUser.getUser_id().equals(child.getParentUserId())) {
                        throw new AccessDeniedException("Bạn không có quyền xem lịch sử khám của bé khác");
                    }
                } else if (effectivePatientId != null) {
                    if (!currentUser.getUser_id().equals(effectivePatientId)) {
                        throw new AccessDeniedException("Bạn không có quyền xem lịch sử khám của người khác");
                    }
                } else {
                    effectivePatientId = currentUser.getUser_id();
                }
            }
        }

        List<Medical_records> rawRecords;
        if (effectiveChildId != null) {
            Long targetChildId = effectiveChildId;
            rawRecords = medical_recordsRepository.findAll().stream()
                    .filter(rec -> rec.getAppoinment() != null
                            && targetChildId.equals(rec.getAppoinment().getChildProfileId()))
                    .toList();
        } else if (effectivePatientId != null) {
            rawRecords = medical_recordsRepository.findByPatientOrAppointmentUserId(effectivePatientId);
        } else if (anchorApp != null) {
            final Long anchorAppId = anchorApp.getAppoinments_id();
            String anchorPhone = anchorApp.getPhone() != null ? anchorApp.getPhone().trim() : "";
            String anchorName = anchorApp.getPatientName() != null ? anchorApp.getPatientName().trim() : "";
            rawRecords = medical_recordsRepository.findAll().stream()
                    .filter(rec -> {
                        if (rec.getAppoinment() != null && anchorAppId.equals(rec.getAppoinment().getAppoinments_id())) {
                            return true;
                        }
                        if (!anchorPhone.isEmpty() && rec.getAppoinment() != null
                                && anchorPhone.equals(rec.getAppoinment().getPhone())
                                && anchorName.equalsIgnoreCase(String.valueOf(rec.getPatientName()).trim())) {
                            return true;
                        }
                        return false;
                    })
                    .toList();
        } else {
            rawRecords = List.of();
        }

        String deptFilter = department != null ? department.trim() : "";
        return rawRecords.stream()
                .filter(rec -> {
                    LocalDate recDate = resolveRecordExamDate(rec);
                    if (from != null && (recDate == null || recDate.isBefore(from))) {
                        return false;
                    }
                    if (to != null && (recDate == null || recDate.isAfter(to))) {
                        return false;
                    }
                    if (!deptFilter.isEmpty()) {
                        String recDept = rec.getEffectiveDepartment();
                        return recDept != null && recDept.equalsIgnoreCase(deptFilter);
                    }
                    return true;
                })
                .sorted(Comparator
                        .comparing(this::resolveRecordExamDate, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Medical_records::getMedical_id, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    public List<String> detectAllergyConflicts(String allergies, String prescription) {
        if (allergies == null || allergies.isBlank() || prescription == null || prescription.isBlank()) {
            return List.of();
        }
        StringBuilder medNamesBuilder = new StringBuilder();
        for (String line : prescription.split("\\r?\\n")) {
            if (line == null || line.isBlank()) {
                continue;
            }
            // Chỉ lấy phần tên thuốc trước dấu phân cách hướng dẫn (" - ", " | ", tab, "–", "—", ": ")
            String medPart = line.split("\\s+-\\s+|\\s+\\|\\s+|\\t|\\s*[–—]\\s+|:\\s+", 2)[0];
            String normLine = stripAccentsAndLower(medPart);
            if (!normLine.isEmpty()) {
                if (medNamesBuilder.length() > 0) {
                    medNamesBuilder.append('\n');
                }
                medNamesBuilder.append(normLine);
            }
        }
        String normPrescription = medNamesBuilder.toString();
        if (normPrescription.isEmpty()) {
            return List.of();
        }
        Set<String> matched = new LinkedHashSet<>();
        String[] rawTokens = allergies.split("[,;/\\n|]+");
        for (String rawToken : rawTokens) {
            String clean = stripAccentsAndLower(rawToken)
                    .replaceFirst("^(di ung thuoc|di ung khang sinh|di ung voi|di ung)\\s+", "")
                    .replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "")
                    .trim();
            if (clean.length() < 2 || NON_ALLERGY_TOKENS.contains(clean)) {
                continue;
            }
            if (containsWholePhrase(normPrescription, clean)) {
                matched.add(clean);
            }
        }
        return new ArrayList<>(matched);
    }

    private void verifyReadAccess(Medical_records record, String username, boolean isAdmin, boolean isDoctor) {
        if (isAdmin) {
            return;
        }
        if (isDoctor) {
            Doctor doctor = doctorRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + username));
            if (!isOwnedByDoctor(record, doctor)) {
                throw new AccessDeniedException("Bạn không có quyền xem phiếu khám của bác sĩ khác");
            }
            return;
        }
        User patient = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bệnh nhân: " + username));
        if (!isOwnedByPatient(record, patient)) {
            throw new AccessDeniedException("Bạn không có quyền xem hoặc in phiếu khám của người khác");
        }
    }

    private boolean isOwnedByDoctor(Medical_records record, Doctor doctor) {
        if (record.getAppoinment() != null && record.getAppoinment().getDoctor() != null) {
            return doctor.getDoctor_id().equals(record.getAppoinment().getDoctor().getDoctor_id());
        }
        if (record.getDoctor_id() != null && record.getDoctor_id().equals(doctor.getDoctor_id())) {
            return true;
        }
        return record.getDoctorName() != null && record.getDoctorName().equalsIgnoreCase(doctor.getUsername());
    }

    private boolean isOwnedByPatient(Medical_records record, User patient) {
        if (record.getPatient_id() != null && patient.getUser_id().equals(record.getPatient_id())) {
            return true;
        }
        Appoinment app = record.getAppoinment();
        if (app != null) {
            if (app.getUser() != null && patient.getUser_id().equals(app.getUser().getUser_id())) {
                return true;
            }
            if (app.getPatient_id() != null && patient.getUser_id().equals(app.getPatient_id())) {
                return true;
            }
        }
        return false;
    }

    private String resolveAppointmentAllergies(Appoinment appointment) {
        if (appointment == null) {
            return null;
        }
        if (appointment.getPatientAllergies() != null && !appointment.getPatientAllergies().isBlank()) {
            return appointment.getPatientAllergies().trim();
        }
        if (appointment.getChildProfileId() != null) {
            return childProfileRepository.findById(appointment.getChildProfileId())
                    .map(ChildProfile::getAllergies)
                    .orElse(null);
        }
        return null;
    }

    private Double resolveAppointmentWeight(Appoinment appointment) {
        if (appointment == null) {
            return null;
        }
        if (appointment.getPatientWeightKg() != null) {
            return appointment.getPatientWeightKg();
        }
        if (appointment.getChildProfileId() != null) {
            return childProfileRepository.findById(appointment.getChildProfileId())
                    .map(ChildProfile::getWeightKg)
                    .orElse(null);
        }
        return null;
    }

    private void validateFollowUpDate(LocalDate followUpDate, LocalDate examDate) {
        if (followUpDate != null && examDate != null && followUpDate.isBefore(examDate)) {
            throw new RuntimeException("Ngày tái khám không được trước ngày khám (" + examDate + ")");
        }
    }

    private void validateFees(Double examFee, Double medicineFee) {
        if (examFee != null && examFee < 0) {
            throw new RuntimeException("Phí khám không được âm");
        }
        if (medicineFee != null && medicineFee < 0) {
            throw new RuntimeException("Tiền thuốc không được âm");
        }
    }

    private AllergyCheckResult evaluateAllergyConflict(
            String allergies,
            String prescription,
            Boolean confirmOverride) {
        List<String> matchedAllergens = detectAllergyConflicts(allergies, prescription);
        if (matchedAllergens.isEmpty()) {
            return new AllergyCheckResult(false, null);
        }
        if (!Boolean.TRUE.equals(confirmOverride)) {
            throw new RuntimeException(
                    "CẢNH BÁO DỊ ỨNG THUỐC: Đơn thuốc khớp với tiền sử dị ứng ("
                            + String.join(", ", matchedAllergens)
                            + "). Bác sĩ cần xác nhận để tiếp tục lưu. "
                            + ALLERGY_WARNING_DISCLAIMER);
        }
        String note = "Bác sĩ đã xác nhận kê đơn dù có cảnh báo khớp dị ứng ("
                + String.join(", ", matchedAllergens)
                + "). "
                + ALLERGY_WARNING_DISCLAIMER;
        return new AllergyCheckResult(true, note);
    }

    private String stripAccentsAndLower(String input) {
        if (input == null) {
            return "";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
        return normalized.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private boolean containsWholePhrase(String text, String phrase) {
        if (text == null || text.isEmpty() || phrase == null || phrase.isEmpty()) {
            return false;
        }
        int idx = 0;
        while ((idx = text.indexOf(phrase, idx)) >= 0) {
            boolean startOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int endIdx = idx + phrase.length();
            boolean endOk = endIdx == text.length() || !Character.isLetterOrDigit(text.charAt(endIdx));
            if (startOk && endOk) {
                return true;
            }
            idx += 1;
        }
        return false;
    }

    private LocalDate resolveRecordExamDate(Medical_records rec) {
        if (rec == null) return null;
        if (rec.getExamDate() != null) return rec.getExamDate();
        if (rec.getAppoinment() != null && rec.getAppoinment().getDate() != null) {
            return rec.getAppoinment().getDate();
        }
        return null;
    }

    private String normalizeRecordStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return "FINAL";
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (!"DRAFT".equals(upper) && !"FINAL".equals(upper)) {
            throw new RuntimeException("Trạng thái phiếu khám chỉ nhận DRAFT hoặc FINAL");
        }
        return upper;
    }

    private String resolveEffectivePrescriptionText(String plainPrescription, String itemsJson) {
        if (plainPrescription != null && !plainPrescription.isBlank()) {
            return plainPrescription;
        }
        if (itemsJson == null || itemsJson.isBlank()) {
            return plainPrescription != null ? plainPrescription : "";
        }
        try {
            JsonNode arr = objectMapper.readTree(itemsJson);
            if (!arr.isArray() || arr.isEmpty()) {
                return "";
            }
            List<String> lines = new ArrayList<>();
            for (JsonNode item : arr) {
                String drug = item.path("drugName").asText("").trim();
                if (drug.isEmpty()) {
                    continue;
                }
                String unit = item.path("unit").asText("").trim();
                String totalQty = item.path("totalQty").asText("").trim();
                String usage = item.path("usage").asText("").trim();
                StringBuilder sb = new StringBuilder(drug);
                if (!totalQty.isEmpty()) {
                    sb.append(" (SL: ").append(totalQty);
                    if (!unit.isEmpty()) {
                        sb.append(' ').append(unit);
                    }
                    sb.append(')');
                }
                if (!usage.isEmpty()) {
                    sb.append(" - ").append(usage);
                }
                lines.add(sb.toString());
            }
            return String.join("\n", lines);
        } catch (Exception ex) {
            return plainPrescription != null ? plainPrescription : "";
        }
    }

    private String combinePrescriptionAndStructuredNames(String plainPrescription, String itemsJson) {
        StringBuilder sb = new StringBuilder();
        if (plainPrescription != null && !plainPrescription.isBlank()) {
            sb.append(plainPrescription);
        }
        if (itemsJson != null && !itemsJson.isBlank()) {
            try {
                JsonNode arr = objectMapper.readTree(itemsJson);
                if (arr.isArray()) {
                    for (JsonNode item : arr) {
                        String drug = item.path("drugName").asText("").trim();
                        if (!drug.isEmpty()) {
                            if (sb.length() > 0) sb.append('\n');
                            sb.append(drug);
                        }
                    }
                }
            } catch (Exception ignored) {
                // Fallback to plain prescription if malformed JSON
            }
        }
        return sb.toString();
    }

    private void syncVitalsIfRequested(User patient, Medical_records savedRecord, Medical_recordReponse dto) {
        if (patient == null || savedRecord == null || dto == null || !Boolean.TRUE.equals(dto.getSyncVitalsToHistory())) {
            return;
        }
        Integer sys = savedRecord.getVitalBpSystolic();
        Integer dia = savedRecord.getVitalBpDiastolic();
        Double sugar = savedRecord.getVitalBloodSugar();
        if ((sys == null || dia == null) && sugar == null) {
            return;
        }
        if ((sys != null && dia != null) && (sys < 50 || sys > 300 || dia < 30 || dia > 200 || sys <= dia)) {
            return;
        }
        if (sugar != null && (sugar <= 0 || sugar > 1000)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(CLINIC_ZONE);
        PatientHealthMetric metric = PatientHealthMetric.builder()
                .patient(patient)
                .measuredAt(now)
                .systolicBp(sys != null && dia != null ? sys : null)
                .diastolicBp(sys != null && dia != null ? dia : null)
                .bloodSugar(sugar)
                .bloodSugarUnit(savedRecord.getVitalBloodSugarUnit() != null && !savedRecord.getVitalBloodSugarUnit().isBlank()
                        ? savedRecord.getVitalBloodSugarUnit().trim()
                        : "mg/dL")
                .measurementContext("Đo tại phòng khám")
                .note("Đồng bộ từ phiếu khám")
                .createdAt(now)
                .build();
        patientHealthMetricRepository.save(metric);
    }

    private record AllergyCheckResult(boolean confirmed, String note) {
    }
}