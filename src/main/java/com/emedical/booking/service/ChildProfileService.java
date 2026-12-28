package com.emedical.booking.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.ChildProfile;
import com.emedical.booking.entity.ChildVaccination;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.ChildVaccinationRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.util.ClinicTextUtils;
import com.emedical.booking.util.ClinicTimeConstants;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class ChildProfileService {

    private final ChildProfileRepository childProfileRepository;
    private final ChildVaccinationRepository childVaccinationRepository;
    private final UserRepository userRepository;
    private final DoctorRepository doctorRepository;
    private final AppoinmentRepository appoinmentRepository;

    @Transactional(readOnly = true)
    public List<ChildProfile> listMyChildren(String username) {
        User parent = getUserByUsername(username);
        return childProfileRepository.findByParentUserIdOrderByIdAsc(parent.getUser_id());
    }

    @Transactional(readOnly = true)
    public List<ChildProfile> listChildrenForDoctor(String doctorUsername) {
        Doctor doctor = getDoctorByUsername(doctorUsername);
        return appoinmentRepository.findDistinctChildProfilesByDoctorId(doctor.getDoctor_id());
    }

    @Transactional(readOnly = true)
    public ChildProfile getChild(Long childId, String username, boolean isAdmin) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyOwnership(child, username, isAdmin, "Bạn không có quyền xem hồ sơ bé của người khác");
        return child;
    }

    @Transactional(readOnly = true)
    public ChildProfile getChildForDoctor(Long childId, String doctorUsername) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        Doctor doctor = getDoctorByUsername(doctorUsername);
        if (!appoinmentRepository.existsByDoctorIdAndChildProfileId(doctor.getDoctor_id(), childId)) {
            throw new AccessDeniedException("Bác sĩ chỉ được xem thông tin hồ sơ bé có lịch hẹn với mình");
        }
        return child;
    }

    public ChildProfile createChild(
            String username,
            String fullName,
            LocalDate dateOfBirth,
            String gender,
            Double weightKg,
            String allergies,
            String vaccinationNote,
            String notes) {
        User parent = getUserByUsername(username);
        validateChildInput(fullName, dateOfBirth, weightKg, true);

        LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
        ChildProfile child = ChildProfile.builder()
                .parent(parent)
                .fullName(fullName.trim())
                .dateOfBirth(dateOfBirth)
                .gender(ClinicTextUtils.trimToNull(gender))
                .weightKg(weightKg)
                .allergies(ClinicTextUtils.trimToNull(allergies))
                .vaccinationNote(ClinicTextUtils.trimToNull(vaccinationNote))
                .notes(ClinicTextUtils.trimToNull(notes))
                .createdAt(now)
                .updatedAt(now)
                .build();

        return childProfileRepository.save(child);
    }

    public ChildProfile updateChild(
            Long childId,
            String username,
            boolean isAdmin,
            String fullName,
            LocalDate dateOfBirth,
            String gender,
            Double weightKg,
            boolean weightProvided,
            String allergies,
            String vaccinationNote,
            String notes) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyOwnership(child, username, isAdmin, "Bạn không có quyền sửa hồ sơ bé của người khác");

        validateChildInput(fullName, dateOfBirth, weightKg, false);

        if (fullName != null && !fullName.isBlank()) {
            child.setFullName(fullName.trim());
        }
        if (dateOfBirth != null) {
            child.setDateOfBirth(dateOfBirth);
        }
        if (gender != null) {
            child.setGender(ClinicTextUtils.trimToNull(gender));
        }
        if (weightProvided) {
            child.setWeightKg(weightKg);
        }
        if (allergies != null) {
            child.setAllergies(ClinicTextUtils.trimToNull(allergies));
        }
        if (vaccinationNote != null) {
            child.setVaccinationNote(ClinicTextUtils.trimToNull(vaccinationNote));
        }
        if (notes != null) {
            child.setNotes(ClinicTextUtils.trimToNull(notes));
        }
        child.setUpdatedAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE));
        return childProfileRepository.save(child);
    }

    public void deleteChild(Long childId, String username, boolean isAdmin) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyOwnership(child, username, isAdmin, "Bạn không có quyền xóa hồ sơ bé của người khác");

        List<Appoinment> linkedAppointments = appoinmentRepository.findByChildProfileId(childId);
        if (!linkedAppointments.isEmpty()) {
            for (Appoinment app : linkedAppointments) {
                app.setChildProfile(null);
            }
            appoinmentRepository.saveAll(linkedAppointments);
        }
        childVaccinationRepository.deleteByChildProfileId(childId);
        childProfileRepository.delete(child);
    }

    @Transactional(readOnly = true)
    public List<ChildVaccination> listVaccinations(
            Long childId,
            String username,
            boolean isAdmin,
            boolean isDoctor) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyChildVaccinationAccess(child, username, isAdmin, isDoctor, "Bạn không có quyền xem lịch tiêm chủng của bé này");
        return childVaccinationRepository.findByChildProfileIdOrderByScheduledDateAscIdAsc(childId);
    }

    public ChildVaccination createVaccination(
            Long childId,
            String username,
            boolean isAdmin,
            boolean isDoctor,
            String vaccineName,
            String doseNumber,
            LocalDate scheduledDate,
            LocalDate administeredDate,
            String status,
            String notes) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyChildVaccinationAccess(child, username, isAdmin, isDoctor, "Bạn không có quyền thêm lịch tiêm chủng cho bé này");

        if (vaccineName == null || vaccineName.isBlank()) {
            throw new RuntimeException("Tên vắc-xin không được để trống");
        }
        String normalizedStatus = normalizeVaccinationStatus(status, administeredDate);
        LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);

        ChildVaccination vac = ChildVaccination.builder()
                .childProfile(child)
                .vaccineName(vaccineName.trim())
                .doseNumber(ClinicTextUtils.trimToNull(doseNumber))
                .scheduledDate(scheduledDate)
                .administeredDate(administeredDate)
                .status(normalizedStatus)
                .notes(ClinicTextUtils.trimToNull(notes))
                .recordedByRole(isAdmin ? "ROLE_ADMIN" : (isDoctor ? "ROLE_DOCTOR" : "ROLE_USER"))
                .recordedBy(username)
                .createdAt(now)
                .updatedAt(now)
                .build();
        return childVaccinationRepository.save(vac);
    }

    public ChildVaccination updateVaccination(
            Long childId,
            Long vacId,
            String username,
            boolean isAdmin,
            boolean isDoctor,
            String vaccineName,
            String doseNumber,
            LocalDate scheduledDate,
            boolean scheduledDateProvided,
            LocalDate administeredDate,
            boolean administeredDateProvided,
            String status,
            String notes) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyChildVaccinationAccess(child, username, isAdmin, isDoctor, "Bạn không có quyền sửa lịch tiêm chủng của bé này");

        ChildVaccination vac = childVaccinationRepository.findById(vacId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy mũi tiêm ID: " + vacId));
        if (!childId.equals(vac.getChildProfileId())) {
            throw new RuntimeException("Mũi tiêm không thuộc hồ sơ bé #" + childId);
        }

        if (vaccineName != null) {
            if (vaccineName.isBlank()) {
                throw new RuntimeException("Tên vắc-xin không được để trống");
            }
            vac.setVaccineName(vaccineName.trim());
        }
        if (doseNumber != null) {
            vac.setDoseNumber(ClinicTextUtils.trimToNull(doseNumber));
        }
        if (scheduledDateProvided) {
            vac.setScheduledDate(scheduledDate);
        }
        if (administeredDateProvided) {
            vac.setAdministeredDate(administeredDate);
        }
        if (status != null && !status.isBlank()) {
            vac.setStatus(normalizeVaccinationStatus(status, vac.getAdministeredDate()));
        } else if (administeredDateProvided && administeredDate != null) {
            vac.setStatus("DONE");
        }
        if (notes != null) {
            vac.setNotes(ClinicTextUtils.trimToNull(notes));
        }
        vac.setUpdatedAt(LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE));
        return childVaccinationRepository.save(vac);
    }

    public void deleteVaccination(
            Long childId,
            Long vacId,
            String username,
            boolean isAdmin,
            boolean isDoctor) {
        ChildProfile child = childProfileRepository.findById(childId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ bé ID: " + childId));
        verifyChildVaccinationAccess(child, username, isAdmin, isDoctor, "Bạn không có quyền xóa lịch tiêm chủng của bé này");

        ChildVaccination vac = childVaccinationRepository.findById(vacId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy mũi tiêm ID: " + vacId));
        if (!childId.equals(vac.getChildProfileId())) {
            throw new RuntimeException("Mũi tiêm không thuộc hồ sơ bé #" + childId);
        }
        childVaccinationRepository.delete(vac);
    }

    private void verifyChildVaccinationAccess(
            ChildProfile child,
            String username,
            boolean isAdmin,
            boolean isDoctor,
            String errorMsg) {
        if (isAdmin) {
            return;
        }
        if (isDoctor) {
            Doctor doctor = getDoctorByUsername(username);
            if (!appoinmentRepository.existsByDoctorIdAndChildProfileId(doctor.getDoctor_id(), child.getId())) {
                throw new AccessDeniedException("Bác sĩ chỉ được truy cập lịch tiêm của bé có lịch hẹn với mình");
            }
            return;
        }
        verifyOwnership(child, username, false, errorMsg);
    }

    private String normalizeVaccinationStatus(String status, LocalDate administeredDate) {
        if (status == null || status.isBlank()) {
            return administeredDate != null ? "DONE" : "PLANNED";
        }
        String upper = status.trim().toUpperCase();
        if (!"PLANNED".equals(upper) && !"DONE".equals(upper)) {
            throw new RuntimeException("Trạng thái mũi tiêm chỉ nhận PLANNED hoặc DONE");
        }
        return upper;
    }

    private User getUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản phụ huynh: " + username));
    }

    private Doctor getDoctorByUsername(String username) {
        return doctorRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy tài khoản bác sĩ: " + username));
    }

    private void verifyOwnership(ChildProfile child, String username, boolean isAdmin, String errorMsg) {
        if (isAdmin) {
            return;
        }
        User currentUser = getUserByUsername(username);
        if (child.getParent() == null || !currentUser.getUser_id().equals(child.getParent().getUser_id())) {
            throw new AccessDeniedException(errorMsg);
        }
    }

    private void validateChildInput(String fullName, LocalDate dateOfBirth, Double weightKg, boolean isCreate) {
        if (isCreate && (fullName == null || fullName.isBlank())) {
            throw new RuntimeException("Họ tên bé không được để trống");
        }
        if (fullName != null && fullName.isBlank()) {
            throw new RuntimeException("Họ tên bé không được để trống");
        }
        if (isCreate && dateOfBirth == null) {
            throw new RuntimeException("Ngày sinh của bé không được để trống");
        }
        if (dateOfBirth != null && dateOfBirth.isAfter(LocalDate.now(ClinicTimeConstants.CLINIC_ZONE))) {
            throw new RuntimeException("Ngày sinh của bé không thể ở tương lai");
        }
        if (weightKg != null && weightKg <= 0) {
            throw new RuntimeException("Cân nặng của bé phải lớn hơn 0");
        }
    }
}