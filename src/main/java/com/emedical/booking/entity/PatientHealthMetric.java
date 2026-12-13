package com.emedical.booking.entity;

import java.io.Serializable;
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
@Table(name = "patient_health_metrics")
public class PatientHealthMetric implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_user_id", nullable = false)
    private User patient;

    @Column(name = "patient_user_id", insertable = false, updatable = false)
    private Long patientUserId;

    @Column(nullable = false)
    private LocalDateTime measuredAt;

    private Integer systolicBp;

    private Integer diastolicBp;

    private Double bloodSugar;

    @Builder.Default
    @Column(length = 20)
    private String bloodSugarUnit = "mg/dL";

    @Column(length = 50)
    private String measurementContext;

    @Column(length = 500)
    private String note;

    private LocalDateTime createdAt;
}
