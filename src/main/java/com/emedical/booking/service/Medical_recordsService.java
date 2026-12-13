package com.emedical.booking.service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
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
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.UserRepository;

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
        Double resolvedWeightKg = resolveAppointmentWeight(linkedAppointment);

        AllergyCheckResult allergyCheck = evaluateAllergyConflict(
                resolvedAllergies,
                medical_recordReponse.getPrescription(),
                medical_recordReponse.getConfirmAllergyOverride());

        Medical_records medical_records = Medical_records.builder()
                .appoinment(linkedAppointment)
                .patient_id(patientId)
                .patientName(patientName)
                .doctor_id(doctorId)
                .doctorName(doctorName)
                .reason(medical_recordReponse.getReason() != null && !medical_recordReponse.getReason().isBlank()
                        ? medical_recordReponse.getReason()
                        : linkedAppointment.getReason())
                .diagnosis(medical_recordReponse.getDiagnosis())
                .treatment(medical_recordReponse.getTreatment())
                .prescription(medical_recordReponse.getPrescription())
                .note(medical_recordReponse.getNote())
                .examDate(examDate)
                .followUpDate(medical_recordReponse.getFollowUpDate())
                .examFee(medical_recordReponse.getExamFee())
                .medicineFee(medical_recordReponse.getMedicineFee())
                .patientAllergies(resolvedAllergies)
                .patientAge(linkedAppointment.getPatientAge())
                .patientAgeMonths(linkedAppointment.getPatientAgeMonths())
                .patientWeightKg(resolvedWeightKg)
                .allergyWarningConfirmed(allergyCheck.confirmed())
                .allergyWarningNote(allergyCheck.note())
                .created_at(LocalDate.now(CLINIC_ZONE).toString())
                .build();

        return medical_recordsRepository.save(medical_records);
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
        if (medical_recordReponse.getPrescription() != null) {
            AllergyCheckResult allergyCheck = evaluateAllergyConflict(
                    allergies,
                    medical_recordReponse.getPrescription(),
                    medical_recordReponse.getConfirmAllergyOverride());
            medical_records.setPrescription(medical_recordReponse.getPrescription());
            medical_records.setAllergyWarningConfirmed(allergyCheck.confirmed());
            medical_records.setAllergyWarningNote(allergyCheck.note());
        }

        if (medical_recordReponse.getDiagnosis() != null) medical_records.setDiagnosis(medical_recordReponse.getDiagnosis());
        if (medical_recordReponse.getNote() != null) medical_records.setNote(medical_recordReponse.getNote());
        if (medical_recordReponse.getTreatment() != null) medical_records.setTreatment(medical_recordReponse.getTreatment());
        if (medical_recordReponse.getReason() != null) medical_records.setReason(medical_recordReponse.getReason());
        if (medical_recordReponse.getPatient_id() != null) medical_records.setPatient_id(medical_recordReponse.getPatient_id());
        if (medical_recordReponse.getUsername() != null) medical_records.setPatientName(medical_recordReponse.getUsername());
        if (medical_recordReponse.getDoctorId() != null) medical_records.setDoctor_id(medical_recordReponse.getDoctorId());
        if (medical_recordReponse.getDoctorUsername() != null) medical_records.setDoctorName(medical_recordReponse.getDoctorUsername());

        return medical_recordsRepository.save(medical_records);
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

    private record AllergyCheckResult(boolean confirmed, String note) {
    }
}