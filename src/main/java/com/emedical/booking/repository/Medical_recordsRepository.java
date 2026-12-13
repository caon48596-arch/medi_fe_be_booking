package com.emedical.booking.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.Medical_records;

@Repository
public interface Medical_recordsRepository extends JpaRepository<Medical_records, Long> {

    @Query("SELECT m FROM Medical_records m WHERE m.doctor_id = :doctorId")
    List<Medical_records> findByDoctorId(@Param("doctorId") Long doctorId);

    @Query("SELECT m FROM Medical_records m WHERE m.patient_id = :patientId")
    List<Medical_records> findByPatientId(@Param("patientId") Long patientId);

    @Query("SELECT m FROM Medical_records m WHERE m.appoinment.appoinments_id = :appointmentId")
    Optional<Medical_records> findByAppointmentId(@Param("appointmentId") Long appointmentId);

    @Query("SELECT m FROM Medical_records m WHERE m.patient_id = :patientId OR (m.appoinment IS NOT NULL AND m.appoinment.user IS NOT NULL AND m.appoinment.user.user_id = :patientId)")
    List<Medical_records> findByPatientOrAppointmentUserId(@Param("patientId") Long patientId);

    @Query("SELECT m FROM Medical_records m WHERE m.followUpDate IS NOT NULL AND m.followUpReminderSent = false AND m.followUpDate BETWEEN :startDate AND :endDate")
    List<Medical_records> findRecordsForFollowUpReminder(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
}
