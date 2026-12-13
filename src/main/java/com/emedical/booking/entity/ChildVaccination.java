package com.emedical.booking.entity;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "child_vaccinations")
public class ChildVaccination implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "child_profile_id", nullable = false)
    private ChildProfile childProfile;

    @Column(name = "child_profile_id", insertable = false, updatable = false)
    private Long childProfileId;

    @Column(nullable = false, length = 150)
    private String vaccineName;

    @Column(length = 50)
    private String doseNumber;

    private LocalDate scheduledDate;

    private LocalDate administeredDate;

    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "PLANNED";

    @Column(length = 500)
    private String notes;

    @Column(length = 30)
    private String recordedByRole;

    @Column(length = 120)
    private String recordedBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
