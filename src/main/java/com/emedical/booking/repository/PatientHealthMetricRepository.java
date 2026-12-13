package com.emedical.booking.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.PatientHealthMetric;

@Repository
public interface PatientHealthMetricRepository extends JpaRepository<PatientHealthMetric, Long> {

    List<PatientHealthMetric> findByPatientUserIdOrderByMeasuredAtDescIdDesc(Long patientUserId);
}
