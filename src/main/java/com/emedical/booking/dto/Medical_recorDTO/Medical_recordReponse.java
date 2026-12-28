package com.emedical.booking.dto.Medical_recorDTO;

import java.time.LocalDate;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Medical_recordReponse {

    private Long medical_recordId;
    private Long appoinmentId;
    private Long appointmentId;
    private String reason;
    private String diagnosis;
    private String treatment;
    private String prescription;
    private String note;
    private LocalDate followUpDate;
    private String followUpTime;
    private Double examFee;
    private Double medicineFee;
    private Boolean confirmAllergyOverride;
    private Long patient_id;
    private String username;
    private Long doctorId;
    private String doctorUsername;

    // HIS Clinical Workbench fields
    private String recordStatus;
    private Integer vitalBpSystolic;
    private Integer vitalBpDiastolic;
    private Integer vitalHeartRate;
    private Double vitalTemperature;
    private Double vitalBloodSugar;
    private String vitalBloodSugarUnit;
    private Double patientWeightKg;
    private Double vitalHeightCm;
    private String icdCode;
    private String secondaryDiagnosis;
    private String clinicalNotes;
    private String paraclinicalOrders;
    private String prescriptionSource;
    private String prescriptionItemsJson;
    private String disposition;
    private String followUpNote;
    private Boolean syncVitalsToHistory;

    public Long getEffectiveAppointmentId() {
        return appoinmentId != null ? appoinmentId : appointmentId;
    }
}
