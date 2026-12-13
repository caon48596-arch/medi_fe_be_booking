package com.emedical.booking.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.ChildVaccination;

@Repository
public interface ChildVaccinationRepository extends JpaRepository<ChildVaccination, Long> {

    List<ChildVaccination> findByChildProfileIdOrderByScheduledDateAscIdAsc(Long childProfileId);

    void deleteByChildProfileId(Long childProfileId);
}
