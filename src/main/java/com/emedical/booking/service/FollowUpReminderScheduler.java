package com.emedical.booking.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.util.ClinicTimeConstants;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
@RequiredArgsConstructor
public class FollowUpReminderScheduler {

    private final Medical_recordsRepository medicalRecordsRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;

    @Scheduled(fixedRate = 30 * 60 * 1000)
    @Transactional
    public int sendUpcomingFollowUpReminders() {
        LocalDate today = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
        LocalDate tomorrow = today.plusDays(1);

        List<Medical_records> candidates = medicalRecordsRepository.findRecordsForFollowUpReminder(today, tomorrow);
        if (candidates.isEmpty()) {
            return 0;
        }

        int sentCount = 0;
        LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);

        for (Medical_records record : candidates) {
            String targetEmail = resolvePatientEmail(record);
            if (targetEmail == null || targetEmail.isBlank()) {
                continue;
            }
            if (emailService.sendFollowUpReminder(record, targetEmail)) {
                record.setFollowUpReminderSent(true);
                record.setFollowUpReminderSentAt(now);
                medicalRecordsRepository.save(record);
                sentCount++;
            }
        }

        if (sentCount > 0) {
            log.info("Đã gửi {} email nhắc ngày tái khám (không gửi trùng).", sentCount);
        }
        return sentCount;
    }

    private String resolvePatientEmail(Medical_records record) {
        if (record == null) {
            return null;
        }
        Appoinment app = record.getAppoinment();
        if (app != null) {
            if (app.getEmail() != null && !app.getEmail().isBlank()) {
                return app.getEmail().trim();
            }
            if (app.getUser() != null && app.getUser().getEmail() != null && !app.getUser().getEmail().isBlank()) {
                return app.getUser().getEmail().trim();
            }
        }
        if (record.getPatient_id() != null) {
            return userRepository.findById(record.getPatient_id())
                    .map(User::getEmail)
                    .filter(email -> email != null && !email.isBlank())
                    .map(String::trim)
                    .orElse(null);
        }
        return null;
    }
}
