package com.emedical.booking.entity;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Entity
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "medical_records")
public class Medical_records implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long medical_id;

    @JsonIgnore
    @OneToOne
    @JoinColumn(name = "medical_records")
    private Appoinment appoinment;

    private Long patient_id;
    private String patientName;
    private Long doctor_id;
    private String doctorName;
    private String created_at;

    private String diagnosis;
    private String reason;
    private String treatment;
    private String prescription;
    private String note;

    @Column(name = "follow_up_date")
    private LocalDate followUpDate;

    @Column(name = "exam_fee")
    private Double examFee;

    @Column(name = "medicine_fee")
    private Double medicineFee;

    @Builder.Default
    @Column(name = "allergy_warning_confirmed", nullable = false, columnDefinition = "boolean default false")
    private boolean allergyWarningConfirmed = false;

    @Column(name = "allergy_warning_note", length = 500)
    private String allergyWarningNote;

    @Column(name = "patient_allergies", length = 500)
    private String patientAllergies;

    @Column(name = "patient_age")
    private Integer patientAge;

    @Column(name = "patient_age_months")
    private Integer patientAgeMonths;

    @Column(name = "patient_weight_kg")
    private Double patientWeightKg;

    @Column(name = "exam_date")
    private LocalDate examDate;

    @Builder.Default
    @Column(name = "follow_up_reminder_sent", nullable = false, columnDefinition = "boolean default false")
    private boolean followUpReminderSent = false;

    @Column(name = "follow_up_reminder_sent_at")
    private LocalDateTime followUpReminderSentAt;

    @JsonProperty("appointmentId")
    public Long getAppointmentId() {
        return appoinment != null ? appoinment.getAppoinments_id() : null;
    }

}
