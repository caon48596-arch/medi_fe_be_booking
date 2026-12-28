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
    @Column(length = 4000)
    private String prescription;
    @Column(length = 1000)
    private String note;

    @Column(name = "follow_up_date")
    private LocalDate followUpDate;

    @Column(name = "follow_up_time", length = 20)
    private String followUpTime;

    @Builder.Default
    @Column(name = "record_status", length = 20, columnDefinition = "varchar(20) default 'FINAL'")
    private String recordStatus = "FINAL";

    @Column(name = "department_name", length = 100)
    private String departmentName;

    @Column(name = "vital_bp_systolic")
    private Integer vitalBpSystolic;

    @Column(name = "vital_bp_diastolic")
    private Integer vitalBpDiastolic;

    @Column(name = "vital_heart_rate")
    private Integer vitalHeartRate;

    @Column(name = "vital_temperature")
    private Double vitalTemperature;

    @Column(name = "vital_blood_sugar")
    private Double vitalBloodSugar;

    @Column(name = "vital_blood_sugar_unit", length = 20)
    private String vitalBloodSugarUnit;

    @Column(name = "vital_height_cm")
    private Double vitalHeightCm;

    @Column(name = "icd_code", length = 30)
    private String icdCode;

    @Column(name = "secondary_diagnosis", length = 500)
    private String secondaryDiagnosis;

    @Column(name = "clinical_notes", length = 2000)
    private String clinicalNotes;

    @Column(name = "paraclinical_orders", length = 2000)
    private String paraclinicalOrders;

    @Column(name = "prescription_source", length = 30)
    private String prescriptionSource;

    @Column(name = "prescription_items_json", columnDefinition = "TEXT")
    private String prescriptionItemsJson;

    @Column(name = "disposition", length = 40)
    private String disposition;

    @Column(name = "follow_up_note", length = 500)
    private String followUpNote;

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

    @Column(name = "pharmacy_status", length = 30)
    private String pharmacyStatus;

    @Column(name = "dispensed_at")
    private LocalDateTime dispensedAt;

    @Column(name = "dispensed_by", length = 100)
    private String dispensedBy;

    @JsonProperty("appointmentId")
    public Long getAppointmentId() {
        return appoinment != null ? appoinment.getAppoinments_id() : null;
    }

    @JsonProperty("patientPhone")
    public String getPatientPhone() {
        return appoinment != null ? appoinment.getPhone() : null;
    }

    @JsonProperty("effectiveDepartment")
    public String getEffectiveDepartment() {
        if (departmentName != null && !departmentName.isBlank()) {
            return departmentName;
        }
        if (appoinment != null && appoinment.getDoctor() != null) {
            return appoinment.getDoctor().getSpecialty();
        }
        return null;
    }

}
