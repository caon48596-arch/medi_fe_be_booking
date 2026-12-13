package com.emedical.booking.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.ClinicDisease;

@Repository
public interface ClinicDiseaseRepository extends JpaRepository<ClinicDisease, Long> {

    List<ClinicDisease> findByDepartmentIdOrderByIdAsc(Long departmentId);
}
