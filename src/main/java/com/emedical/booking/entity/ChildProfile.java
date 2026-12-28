package com.emedical.booking.entity;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

import com.emedical.booking.util.ClinicTimeConstants;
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
import jakarta.persistence.Transient;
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
@Table(name = "child_profiles")
public class ChildProfile implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_user_id", nullable = false)
    private User parent;

    @Column(name = "parent_user_id", insertable = false, updatable = false)
    private Long parentUserId;

    @Column(nullable = false, length = 120)
    private String fullName;

    @Column(nullable = false)
    private LocalDate dateOfBirth;

    @Column(length = 20)
    private String gender;

    private Double weightKg;

    @Column(length = 500)
    private String allergies;

    @Column(length = 500)
    private String vaccinationNote;

    @Column(length = 500)
    private String notes;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    @Transient
    public Integer getAgeYears() {
        return getAgeYearsOn(LocalDate.now(ClinicTimeConstants.CLINIC_ZONE));
    }

    @Transient
    public Integer getAgeMonths() {
        return getAgeMonthsOn(LocalDate.now(ClinicTimeConstants.CLINIC_ZONE));
    }

    public Integer getAgeYearsOn(LocalDate referenceDate) {
        return calculateAgeYears(dateOfBirth, referenceDate);
    }

    public Integer getAgeMonthsOn(LocalDate referenceDate) {
        return calculateAgeMonths(dateOfBirth, referenceDate);
    }

    public static Integer calculateAgeYears(LocalDate dateOfBirth, LocalDate referenceDate) {
        if (dateOfBirth == null) {
            return null;
        }
        LocalDate ref = referenceDate != null ? referenceDate : LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
        if (dateOfBirth.isAfter(ref)) {
            return 0;
        }
        return Math.max(0, Period.between(dateOfBirth, ref).getYears());
    }

    public static Integer calculateAgeMonths(LocalDate dateOfBirth, LocalDate referenceDate) {
        Integer years = calculateAgeYears(dateOfBirth, referenceDate);
        if (years == null || years > 0) {
            return null;
        }
        LocalDate ref = referenceDate != null ? referenceDate : LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
        if (dateOfBirth.isAfter(ref)) {
            return 0;
        }
        return Math.max(0, Period.between(dateOfBirth, ref).getMonths());
    }

    @Transient
    public String getAgeDisplay() {
        Integer years = getAgeYears();
        if (years == null) {
            return null;
        }
        if (years == 0) {
            Integer months = getAgeMonths();
            return (months != null ? months : 0) + " tháng tuổi";
        }
        return years + " tuổi";
    }
}