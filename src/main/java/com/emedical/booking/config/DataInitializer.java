package com.emedical.booking.config;

import java.sql.Connection;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.ClinicCatalogService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private static final List<String> MOCK_DOCTOR_USERNAMES = List.of("bacsi_an", "bacsi_mai", "bacsi_tung");

    private final UserRepository userRepository;
    private final DoctorRepository doctorRepository;
    private final DoctorSlotRepository doctorSlotRepository;
    private final AppoinmentRepository appoinmentRepository;
    private final Medical_recordsRepository medicalRecordsRepository;
    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final ClinicCatalogService clinicCatalogService;

    @Override
    public void run(String... args) {
        log.info("Bắt đầu kiểm tra và dọn dẹp toàn bộ dữ liệu mẫu/ảo trong cơ sở dữ liệu...");

        try {
            appoinmentRepository.findAll().forEach(app -> {
                String patient = app.getPatientName();
                String reason = app.getReason();
                if ("tranminhquan".equalsIgnoreCase(patient)
                        || "Trần Minh Quân".equalsIgnoreCase(patient)
                        || (reason != null && (reason.contains("Khám định kỳ huyết áp")
                                || reason.contains("Tư vấn liệu trình dị ứng")
                                || reason.contains("Khám Thần Kinh")))) {
                    log.info("Xóa lịch hẹn mẫu: ID #{}", app.getAppoinments_id());
                    appoinmentRepository.delete(app);
                }
            });

            medicalRecordsRepository.findAll().forEach(rec -> {
                String patient = rec.getPatientName();
                String diag = rec.getDiagnosis();
                if ("Trần Minh Quân".equalsIgnoreCase(patient)
                        || "tranminhquan".equalsIgnoreCase(patient)
                        || (diag != null && (diag.contains("Tăng huyết áp vô căn")
                                || diag.contains("Rối loạn lipid máu")))) {
                    log.info("Xóa hồ sơ bệnh án mẫu: ID #{}", rec.getMedical_id());
                    medicalRecordsRepository.delete(rec);
                }
            });

            userRepository.findByUsername("tranminhquan").ifPresent(user -> {
                log.info("Xóa tài khoản bệnh nhân mẫu: tranminhquan");
                userRepository.delete(user);
            });

            for (String mockDoc : MOCK_DOCTOR_USERNAMES) {
                doctorRepository.findByUsername(mockDoc).ifPresent(doc -> {
                    List<DoctorSlot> slots = doctorSlotRepository.findByDoctorUsername(mockDoc);
                    if (!slots.isEmpty()) {
                        doctorSlotRepository.deleteAll(slots);
                    }
                    log.info("Xóa tài khoản bác sĩ mẫu: {}", mockDoc);
                    doctorRepository.delete(doc);
                });
            }

            log.info("Hoàn tất: Cơ sở dữ liệu đã sạch 100% dữ liệu ảo. Hệ thống sẵn sàng nhận dữ liệu thật từ người dùng.");
        } catch (Exception e) {
            log.warn("Lưu ý khi dọn dẹp dữ liệu ảo: {}", e.getMessage());
        }

        ensureSlotReuseConstraintRemoved();
        ensurePhoneColumnsVarchar();
        ensureDoctorPriceNullable();
        clinicCatalogService.seedDefaultCatalogIfEmpty();
    }

    /**
     * Drops legacy unique constraint on appoinments.doctor_slots_id created by earlier @OneToOne mapping
     * so a DoctorSlot can accept new bookings after an earlier appointment is COMPLETED.
     */
    private void ensureSlotReuseConstraintRemoved() {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product != null && product.toLowerCase().contains("postgresql")) {
                jdbcTemplate.execute("""
                        DO $$
                        DECLARE r RECORD;
                        BEGIN
                            FOR r IN (
                                SELECT con.conname
                                FROM pg_constraint con
                                JOIN pg_class rel ON rel.oid = con.conrelid
                                JOIN pg_attribute att ON att.attrelid = rel.oid AND att.attnum = ANY(con.conkey)
                                WHERE rel.relname = 'appoinments'
                                  AND con.contype = 'u'
                                  AND lower(att.attname) = 'doctorslots_id'
                            ) LOOP
                                EXECUTE format('ALTER TABLE appoinments DROP CONSTRAINT IF EXISTS %I', r.conname);
                            END LOOP;
                        END $$;
                        """);
                jdbcTemplate.execute("""
                        CREATE UNIQUE INDEX IF NOT EXISTS uq_appoinments_active_slot
                        ON appoinments (doctorslots_id)
                        WHERE doctorslots_id IS NOT NULL
                          AND status IN ('PENDING', 'CONFIRMED', 'REASSIGNED_PENDING')
                        """);
            }
        } catch (Exception e) {
            log.debug("Không cần hoặc không thể gỡ constraint cũ trên appoinments.DoctorSlots_id: {}", e.getMessage());
        }
    }

    private void ensurePhoneColumnsVarchar() {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product != null && product.toLowerCase().contains("postgresql")) {
                jdbcTemplate.execute("""
                        DO $$
                        DECLARE r RECORD;
                        BEGIN
                            FOR r IN (
                                SELECT table_name
                                FROM information_schema.columns
                                WHERE table_schema = current_schema()
                                  AND table_name IN ('users', 'appoinments')
                                  AND column_name = 'phone'
                                  AND data_type IN ('integer', 'bigint', 'smallint')
                            ) LOOP
                                EXECUTE format('ALTER TABLE %I ALTER COLUMN phone TYPE varchar(20) USING phone::varchar', r.table_name);
                            END LOOP;
                        END $$;
                        """);
            }
        } catch (Exception e) {
            log.warn("Không thể chuyển đổi kiểu cột phone sang varchar(20): {}", e.getMessage());
        }
    }

    private void ensureDoctorPriceNullable() {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product != null && product.toLowerCase().contains("postgresql")) {
                jdbcTemplate.execute("""
                        DO $$
                        BEGIN
                            IF EXISTS (
                                SELECT 1
                                FROM information_schema.columns
                                WHERE table_schema = current_schema()
                                  AND table_name = 'doctors'
                                  AND column_name = 'price'
                                  AND is_nullable = 'NO'
                            ) THEN
                                ALTER TABLE doctors ALTER COLUMN price DROP NOT NULL;
                            END IF;
                        END $$;
                        """);
            }
        } catch (Exception e) {
            log.warn("Không thể cập nhật nullable cho cột doctors.price: {}", e.getMessage());
        }
    }
}
