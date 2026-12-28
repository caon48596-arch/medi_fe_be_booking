package com.emedical.booking.service;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.AppointmentStatus;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.util.ClinicTimeConstants;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
@RequiredArgsConstructor
public class AppointmentReminderScheduler {

    private static final List<String> ACTIVE_REMINDER_STATUSES = List.of(
            AppointmentStatus.PENDING.name(),
            AppointmentStatus.REASSIGNED_PENDING.name(),
            AppointmentStatus.CONFIRMED.name());

    private final AppoinmentRepository appoinmentRepository;
    private final EmailService emailService;

    @Scheduled(fixedRate = 30 * 60 * 1000)
    @Transactional
    public void sendUpcomingAppointmentReminders() {
        ZonedDateTime now = ZonedDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
        ZonedDateTime cutoff = now.plusHours(24);

        List<Appoinment> candidates = appoinmentRepository.findAppointmentsForReminder(
                ACTIVE_REMINDER_STATUSES,
                now.toLocalDate(),
                cutoff.toLocalDate());

        if (candidates.isEmpty()) {
            return;
        }

        LocalDateTime nowLocal = now.toLocalDateTime();
        LocalDateTime cutoffLocal = cutoff.toLocalDateTime();
        int sentCount = 0;

        for (Appoinment appt : candidates) {
            if (appt.getDate() == null) {
                continue;
            }
            LocalTime startTime = appt.getStartTime() != null ? appt.getStartTime() : LocalTime.MIDNIGHT;
            LocalDateTime apptDateTime = LocalDateTime.of(appt.getDate(), startTime);
            if (apptDateTime.isBefore(nowLocal) || apptDateTime.isAfter(cutoffLocal)) {
                continue;
            }

            if (emailService.sendAppointmentReminder(appt)) {
                appt.setReminderSent(true);
                appoinmentRepository.save(appt);
                sentCount++;
            }
        }

        if (sentCount > 0) {
            log.info("Đã gửi {} email nhắc lịch hẹn khám sắp tới trong vòng 24 giờ.", sentCount);
        }
    }
}
