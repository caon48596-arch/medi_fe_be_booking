package com.emedical.booking.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.DoctorSlot;

@Repository
public interface DoctorSlotRepository extends JpaRepository<DoctorSlot, Long> {

    @Query("SELECT ds FROM DoctorSlot ds WHERE ds.doctor.doctor_id = :doctorId")
    List<DoctorSlot> findByDoctorId(@Param("doctorId") Long doctorId);

    @Query("SELECT ds FROM DoctorSlot ds WHERE ds.doctor.username = :username")
    List<DoctorSlot> findByDoctorUsername(@Param("username") String username);

    @Query("SELECT ds FROM DoctorSlot ds WHERE ds.DoctorSlot_Id = :doctorSlotId")
    Optional<DoctorSlot> findByDoctorSlot_Id(@Param("doctorSlotId") Long doctorSlotId);

    boolean existsByUsername(String username);

    @Query("SELECT ds FROM DoctorSlot ds WHERE ds.doctor.doctor_id != :doctorId AND ds.doctor.specialty = :specialty AND (ds.date = :date OR ds.workDate = :date) AND ds.book = :isBooked AND ds.active = true")
    List<DoctorSlot> findByDoctor_IdNotAndDoctor_SpecialtyAndDateAndIsBooked(
            @Param("doctorId") Long doctorId,
            @Param("specialty") String specialty,
            @Param("date") LocalDate date,
            @Param("isBooked") boolean isBooked);

    @Query("SELECT ds FROM DoctorSlot ds WHERE (ds.date = :date OR ds.workDate = :date) AND ds.startTime = :startTime AND ds.active = true AND ds.book = false ORDER BY ds.DoctorSlot_Id ASC")
    List<DoctorSlot> findAvailableSlotsByDateAndStartTime(
            @Param("date") LocalDate date,
            @Param("startTime") LocalTime startTime);

    @Query("SELECT ds FROM DoctorSlot ds WHERE (ds.date = :date OR ds.workDate = :date) AND ds.active = true AND ds.book = false ORDER BY ds.startTime ASC, ds.DoctorSlot_Id ASC")
    List<DoctorSlot> findAvailableSlotsByDate(@Param("date") LocalDate date);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DoctorSlot ds SET ds.book = true, ds.active = true WHERE ds.DoctorSlot_Id = :slotId AND ds.book = false AND ds.active = true")
    int occupySlotAtomically(@Param("slotId") Long slotId);

}
