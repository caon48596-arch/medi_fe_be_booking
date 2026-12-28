package com.emedical.booking.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.emedical.booking.entity.OnlineConsultation;

@Repository
public interface OnlineConsultationRepository extends JpaRepository<OnlineConsultation, Long> {
    List<OnlineConsultation> findAllByOrderByCreatedAtDesc();
}
