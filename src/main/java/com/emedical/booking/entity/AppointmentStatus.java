package com.emedical.booking.entity;

public enum AppointmentStatus {
    PENDING,
    CONFIRMED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    NO_SHOW_PENDING_CALL,
    NO_SHOW_CANCELLED,
    REJECTED_NO_DOCTOR_AVAILABLE,
    REASSIGNED_PENDING
}
