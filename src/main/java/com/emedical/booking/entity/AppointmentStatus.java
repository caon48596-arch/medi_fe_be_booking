package com.emedical.booking.entity;

public enum AppointmentStatus {
    PENDING,
    CONFIRMED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    REJECTED_NO_DOCTOR_AVAILABLE,
    REASSIGNED_PENDING
}
