package com.emedical.booking.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.ChildProfile;

@Repository
public interface AppoinmentRepository extends JpaRepository<Appoinment, Long> {

    @Query("SELECT a FROM Appoinment a WHERE a.user.user_id = :userId")
    List<Appoinment> findByUser_Id(@Param("userId") Long userId);

    @Query("SELECT a FROM Appoinment a WHERE a.doctor.doctor_id = :doctorId")
    List<Appoinment> findByDoctorId(@Param("doctorId") Long doctorId);

    List<Appoinment> findByPatientName(String patientName);

    List<Appoinment> findByDoctorUsername(String doctorUsername);

    @Query("SELECT a FROM Appoinment a WHERE a.doctor.doctor_id = :doctorId AND a.status = :status")
    List<Appoinment> findByDoctor_IdAndStatus(@Param("doctorId") Long doctorId, @Param("status") String status);

    @Query("SELECT a FROM Appoinment a WHERE a.doctorSlot.DoctorSlot_Id = :slotId")
    List<Appoinment> findByDoctorSlotId(@Param("slotId") Long slotId);

    @Query("SELECT a FROM Appoinment a WHERE a.childProfile.id = :childProfileId")
    List<Appoinment> findByChildProfileId(@Param("childProfileId") Long childProfileId);

    @Query("SELECT COUNT(a) > 0 FROM Appoinment a WHERE a.doctor.doctor_id = :doctorId AND a.childProfile.id = :childProfileId")
    boolean existsByDoctorIdAndChildProfileId(@Param("doctorId") Long doctorId, @Param("childProfileId") Long childProfileId);

    @Query("SELECT DISTINCT a.childProfile FROM Appoinment a WHERE a.doctor.doctor_id = :doctorId AND a.childProfile IS NOT NULL")
    List<ChildProfile> findDistinctChildProfilesByDoctorId(@Param("doctorId") Long doctorId);

    @Query("SELECT COUNT(a) > 0 FROM Appoinment a WHERE a.doctor.doctor_id = :doctorId AND ((a.user IS NOT NULL AND a.user.user_id = :patientUserId) OR a.patient_id = :patientUserId)")
    boolean existsByDoctorIdAndPatientUserId(@Param("doctorId") Long doctorId, @Param("patientUserId") Long patientUserId);

    @Query("SELECT COUNT(a) FROM Appoinment a WHERE a.doctor.doctor_id = :doctorId AND a.date = :date AND a.status NOT IN ('CANCELLED', 'REJECTED_NO_DOCTOR_AVAILABLE')")
    long countActiveByDoctorAndDate(@Param("doctorId") Long doctorId, @Param("date") LocalDate date);

    @Query("SELECT a FROM Appoinment a WHERE a.reminderSent = false AND a.email IS NOT NULL AND a.email <> '' AND a.status IN :statuses AND a.date BETWEEN :startDate AND :endDate")
    List<Appoinment> findAppointmentsForReminder(
            @Param("statuses") List<String> statuses,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

}
