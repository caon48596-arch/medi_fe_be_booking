package com.emedical.booking.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.PatientHealthMetric;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.PatientHealthMetricRepository;
import com.emedical.booking.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class PatientHealthService {

    private final PatientHealthMetricRepository metricRepository;
    private final UserRepository userRepository;
    private final DoctorRepository doctorRepository;
    private final AppoinmentRepository appoinmentRepository;
    private final Medical_recordsRepository medicalRecordsRepository;

    public PatientHealthMetric createMetric(
            String username,
            LocalDateTime measuredAt,
            Integer systolicBp,
            Integer diastolicBp,
            Double bloodSugar,
            String bloodSugarUnit,
            String measurementContext,
            String note) {
        User patient = getUserByUsername(username);
        validateMetricInput(systolicBp, diastolicBp, bloodSugar);

        LocalDateTime now = LocalDateTime.now(AppoinmentService.CLINIC_ZONE);
        LocalDateTime effectiveMeasuredAt = measuredAt != null ? measuredAt : now;
        if (effectiveMeasuredAt.isAfter(now.plusMinutes(5))) {
            throw new RuntimeException("Thời điểm đo không thể ở tương lai");
        }

        PatientHealthMetric metric = PatientHealthMetric.builder()
                .patient(patient)
                .measuredAt(effectiveMeasuredAt)
                .systolicBp(systolicBp)
                .diastolicBp(diastolicBp)
                .bloodSugar(bloodSugar)
                .bloodSugarUnit(trimToDefault(bloodSugarUnit, "mg/dL"))
                .measurementContext(trimToNull(measurementContext))
                .note(trimToNull(note))
                .createdAt(now)
                .build();

        return metricRepository.save(metric);
    }

    @Transactional(readOnly = true)
    public List<PatientHealthMetric> listMyMetrics(String username) {
        User patient = getUserByUsername(username);
        return metricRepository.findByPatientUserIdOrderByMeasuredAtDescIdDesc(patient.getUser_id());
    }

    @Transactional(readOnly = true)
    public List<PatientHealthMetric> listPatientMetrics(
            Long patientUserId,
            String actorUsername,
            boolean isAdmin,
            boolean isDoctor) {
        if (isAdmin) {
            return metricRepository.findByPatientUserIdOrderByMeasuredAtDescIdDesc(patientUserId);
        }
        if (isDoctor) {
            Doctor doctor = doctorRepository.findByUsername(actorUsername)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + actorUsername));
            if (!appoinmentRepository.existsByDoctorIdAndPatientUserId(doctor.getDoctor_id(), patientUserId)) {
                throw new AccessDeniedException("Bác sĩ chỉ được xem chỉ số sức khỏe của bệnh nhân có lịch hẹn với mình");
            }
            return metricRepository.findByPatientUserIdOrderByMeasuredAtDescIdDesc(patientUserId);
        }
        User currentUser = getUserByUsername(actorUsername);
        if (!currentUser.getUser_id().equals(patientUserId)) {
            throw new AccessDeniedException("Bạn không có quyền xem chỉ số sức khỏe của người khác");
        }
        return metricRepository.findByPatientUserIdOrderByMeasuredAtDescIdDesc(patientUserId);
    }

    public void deleteMetric(Long metricId, String actorUsername, boolean isAdmin) {
        PatientHealthMetric metric = metricRepository.findById(metricId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bản ghi chỉ số ID: " + metricId));
        if (!isAdmin) {
            User currentUser = getUserByUsername(actorUsername);
            if (!currentUser.getUser_id().equals(metric.getPatientUserId())) {
                throw new AccessDeniedException("Bạn không có quyền xóa chỉ số sức khỏe của người khác");
            }
        }
        metricRepository.delete(metric);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listFollowUps(String actorUsername, boolean isAdmin, boolean isDoctor) {
        List<Medical_records> records;
        if (isAdmin) {
            records = medicalRecordsRepository.findAll();
        } else if (isDoctor) {
            Doctor doctor = doctorRepository.findByUsername(actorUsername)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + actorUsername));
            records = medicalRecordsRepository.findByDoctorId(doctor.getDoctor_id());
        } else {
            User patient = getUserByUsername(actorUsername);
            records = medicalRecordsRepository.findByPatientOrAppointmentUserId(patient.getUser_id());
        }

        return records.stream()
                .filter(rec -> rec.getFollowUpDate() != null)
                .sorted(Comparator.comparing(Medical_records::getFollowUpDate).thenComparing(Medical_records::getMedical_id))
                .map(rec -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("medicalId", rec.getMedical_id());
                    item.put("appointmentId", rec.getAppointmentId());
                    item.put("patientName", rec.getPatientName());
                    item.put("doctorName", rec.getDoctorName());
                    item.put("diagnosis", rec.getDiagnosis());
                    item.put("examDate", rec.getExamDate());
                    item.put("followUpDate", rec.getFollowUpDate());
                    item.put("followUpReminderSent", rec.isFollowUpReminderSent());
                    item.put("followUpReminderSentAt", rec.getFollowUpReminderSentAt());
                    return item;
                })
                .toList();
    }

    private User getUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bệnh nhân: " + username));
    }

    private void validateMetricInput(Integer systolicBp, Integer diastolicBp, Double bloodSugar) {
        boolean hasSys = systolicBp != null;
        boolean hasDia = diastolicBp != null;
        if (hasSys != hasDia) {
            throw new RuntimeException("Vui lòng nhập đầy đủ cả huyết áp tâm thu và tâm trương");
        }
        if (hasSys) {
            if (systolicBp < 50 || systolicBp > 300 || diastolicBp < 30 || diastolicBp > 200) {
                throw new RuntimeException("Giá trị huyết áp nằm ngoài ngưỡng hợp lệ (50–300 / 30–200 mmHg)");
            }
            if (systolicBp <= diastolicBp) {
                throw new RuntimeException("Huyết áp tâm thu phải lớn hơn huyết áp tâm trương");
            }
        }
        if (bloodSugar != null && (bloodSugar <= 0 || bloodSugar > 1000)) {
            throw new RuntimeException("Chỉ số đường huyết phải lớn hơn 0 và không vượt quá 1000");
        }
        if (!hasSys && bloodSugar == null) {
            throw new RuntimeException("Vui lòng nhập ít nhất huyết áp hoặc đường huyết");
        }
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String trimToDefault(String value, String fallback) {
        String trimmed = trimToNull(value);
        return trimmed != null ? trimmed : fallback;
    }
}
