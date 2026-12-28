package com.emedical.booking.entity;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Column;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@NoArgsConstructor
@Entity
@Builder
@Table(name = "appoinments")
@Data
public class Appoinment implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long appoinments_id;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne
    @JoinColumn(name = "Doctor_id")
    private Doctor doctor;

    @ManyToOne
    @JoinColumn(name = "DoctorSlots_id")
    private DoctorSlot doctorSlot;

    @JsonIgnore
    @OneToOne(mappedBy = "appoinment")
    private Medical_records medical_records;

    @Column(name = "DoctorSlots_id", insertable = false, updatable = false)
    private Long doctorSlot_id;
    
    @Column(name = "Doctor_id", insertable = false, updatable = false)
    private Long doctor_id;
    
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "child_profile_id")
    private ChildProfile childProfile;

    @Column(name = "child_profile_id", insertable = false, updatable = false)
    private Long childProfileId;

    private String patientName;
    @Column(name = "patient_age")
    private Integer patientAge;
    @Column(name = "patient_age_months")
    private Integer patientAgeMonths;
    @Column(name = "patient_allergies", length = 500)
    private String patientAllergies;
    @Column(name = "patient_weight_kg")
    private Double patientWeightKg;
    @Builder.Default
    @Column(name = "emergency_warning", nullable = false, columnDefinition = "boolean default false")
    private boolean emergencyWarning = false;
    @Column(name = "emergency_symptoms", length = 500)
    private String emergencySymptoms;
    private Long patient_id;
    private String doctorUsername;
    private LocalDate date;
    private String email;
    private String phone;
    private String created_at;
    private String reason;
    private String status;
    private LocalTime startTime;
    private boolean active;
    private boolean reminderSent;

    @Column(name = "checked_in_at")
    private LocalDateTime checkedInAt;

    @Column(name = "exam_started_at")
    private LocalDateTime examStartedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "queue_order")
    private Integer queueOrder;

    @Column(name = "no_show_note", length = 500)
    private String noShowNote;
}