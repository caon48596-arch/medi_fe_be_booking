package com.emedical.booking.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.ChildProfile;

@Repository
public interface ChildProfileRepository extends JpaRepository<ChildProfile, Long> {

    @Query("SELECT c FROM ChildProfile c WHERE c.parent.user_id = :parentUserId ORDER BY c.id ASC")
    List<ChildProfile> findByParentUserIdOrderByIdAsc(@Param("parentUserId") Long parentUserId);

    @Query("SELECT c.dateOfBirth FROM ChildProfile c WHERE c.id = :id")
    Optional<LocalDate> findDateOfBirthById(@Param("id") Long id);
}