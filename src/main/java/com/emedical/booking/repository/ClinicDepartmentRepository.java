package com.emedical.booking.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.ClinicDepartment;

@Repository
public interface ClinicDepartmentRepository extends JpaRepository<ClinicDepartment, Long> {

    List<ClinicDepartment> findAllByOrderByIdAsc();

    Optional<ClinicDepartment> findByCodeIgnoreCase(String code);

    Optional<ClinicDepartment> findByNameIgnoreCase(String name);
}
