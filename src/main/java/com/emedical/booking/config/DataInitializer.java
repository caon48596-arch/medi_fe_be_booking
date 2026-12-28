package com.emedical.booking.config;

import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.sql.DataSource;

import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.MedicineInventory;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.MedicineInventoryRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.ClinicCatalogService;
import com.emedical.booking.util.ClinicTimeConstants;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private static final List<String> MOCK_DOCTOR_USERNAMES = List.of("bacsi_an", "bacsi_mai", "bacsi_tung");
    private static final String DEFAULT_SEED_DOCTOR_PASSWORD = "AnTam@2026";
    private static final int SEED_DAYS_AHEAD = 14;
    private static final LocalTime CLINIC_OPEN = LocalTime.of(7, 30);
    private static final LocalTime CLINIC_CLOSE = LocalTime.of(20, 0);

    private record SampleDoctorSeed(
            String username,
            String email,
            String specialty,
            String roomNumber,
            Integer price) {}

    private static final List<SampleDoctorSeed> SAMPLE_DOCTORS = List.of(
            new SampleDoctorSeed("bs_minh", "bs.minh@gmail.com", "Nội tổng quát", "P101", 150000),
            new SampleDoctorSeed("bs_lan", "bs.lan@gmail.com", "Nhi", "P102", 150000),
            new SampleDoctorSeed("bs_hung", "bs.hung@gmail.com", "Nội tổng quát", "P103", 150000));

    private final UserRepository userRepository;
    private final DoctorRepository doctorRepository;
    private final DoctorSlotRepository doctorSlotRepository;
    private final AppoinmentRepository appoinmentRepository;
    private final Medical_recordsRepository medicalRecordsRepository;
    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final ClinicCatalogService clinicCatalogService;
    private final PasswordEncoder passwordEncoder;
    private final MedicineInventoryRepository medicineInventoryRepository;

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
        seedDefaultDoctorsAndFixedSlots();
        seedInternalAccountsAndInventory();
    }

    /**
     * Khởi tạo idempotent tài khoản mẫu ADMIN, STAFF và danh mục tồn kho thuốc cơ bản.
     */
    private void seedInternalAccountsAndInventory() {
        try {
            if (!userRepository.existsByUsername("admin_antam")
                    && userRepository.findByEmailIgnoreCase("admin@antam.vn").isEmpty()) {
                userRepository.save(User.builder()
                        .username("admin_antam")
                        .email("admin@antam.vn")
                        .password(passwordEncoder.encode(DEFAULT_SEED_DOCTOR_PASSWORD))
                        .full_name("Quản trị viên An Tâm")
                        .phone("0901000001")
                        .role("ROLE_ADMIN")
                        .active(true)
                        .build());
                log.info("Khởi tạo tài khoản ADMIN mẫu: admin_antam (admin@antam.vn)");
            }

            if (!userRepository.existsByUsername("staff_quay")
                    && userRepository.findByEmailIgnoreCase("staff.quay@gmail.com").isEmpty()) {
                userRepository.save(User.builder()
                        .username("staff_quay")
                        .email("staff.quay@gmail.com")
                        .password(passwordEncoder.encode(DEFAULT_SEED_DOCTOR_PASSWORD))
                        .full_name("Nhân viên quầy CSKH")
                        .phone("0901000002")
                        .role("ROLE_STAFF")
                        .active(true)
                        .build());
                log.info("Khởi tạo tài khoản STAFF mẫu: staff_quay (staff.quay@gmail.com)");
            }

            if (medicineInventoryRepository.count() == 0) {
                LocalDateTime now = LocalDateTime.now(ClinicTimeConstants.CLINIC_ZONE);
                medicineInventoryRepository.saveAll(List.of(
                        MedicineInventory.builder().name("Paracetamol 500mg").unit("Viên").stockQuantity(180).lowStockThreshold(30).note("Hạ sốt, giảm đau").updatedAt(now).build(),
                        MedicineInventory.builder().name("Amlodipin 5mg").unit("Viên").stockQuantity(60).lowStockThreshold(20).note("Hỗ trợ huyết áp").updatedAt(now).build(),
                        MedicineInventory.builder().name("Amoxicillin 500mg").unit("Viên").stockQuantity(14).lowStockThreshold(20).note("Cần nhập thêm hàng").updatedAt(now).build(),
                        MedicineInventory.builder().name("Vitamin D3 + K2 Drops").unit("Lọ").stockQuantity(35).lowStockThreshold(10).note("Dùng cho Nhi khoa").updatedAt(now).build(),
                        MedicineInventory.builder().name("Omeprazol 20mg").unit("Viên").stockQuantity(95).lowStockThreshold(20).note("Hỗ trợ dạ dày").updatedAt(now).build()
                ));
                log.info("Khởi tạo 5 mặt hàng tồn kho thuốc mẫu.");
            }
        } catch (Exception e) {
            log.warn("Lưu ý khi khởi tạo tài khoản nội bộ/kho thuốc mẫu: {}", e.getMessage());
        }
    }

    /**
     * Khởi tạo idempotent 3 bác sĩ mẫu (Gmail dễ nhớ) và lịch khung giờ cố định 30 phút (07:30 - 20:00)
     * trong 14 ngày tới. Chỉ tạo khi chưa tồn tại, tuyệt đối không ghi đè dữ liệu thật hoặc ca đã đặt.
     */
    private void seedDefaultDoctorsAndFixedSlots() {
        try {
            LocalDate today = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
            for (SampleDoctorSeed seed : SAMPLE_DOCTORS) {
                Doctor doctor = doctorRepository.findByEmailIgnoreCase(seed.email())
                        .or(() -> doctorRepository.findByUsername(seed.username()))
                        .orElseGet(() -> {
                            Doctor created = Doctor.builder()
                                    .username(seed.username())
                                    .email(seed.email())
                                    .password(passwordEncoder.encode(DEFAULT_SEED_DOCTOR_PASSWORD))
                                    .specialty(seed.specialty())
                                    .room_number(seed.roomNumber())
                                    .price(seed.price())
                                    .active(true)
                                    .book(false)
                                    .build();
                            Doctor saved = doctorRepository.save(created);
                            log.info("Khởi tạo bác sĩ mẫu: {} ({}) - Khoa {}", saved.getUsername(), saved.getEmail(), saved.getSpecialty());
                            return saved;
                        });

                List<DoctorSlot> existingSlots = doctorSlotRepository.findByDoctorId(doctor.getDoctor_id());
                Set<String> existingKeys = new HashSet<>();
                for (DoctorSlot s : existingSlots) {
                    LocalDate slotDate = s.getWorkDate() != null ? s.getWorkDate() : s.getDate();
                    if (slotDate != null && s.getStartTime() != null) {
                        existingKeys.add(slotDate + "|" + s.getStartTime());
                    }
                }

                List<DoctorSlot> toCreate = new ArrayList<>();
                for (int dayOffset = 0; dayOffset < SEED_DAYS_AHEAD; dayOffset++) {
                    LocalDate targetDate = today.plusDays(dayOffset);
                    for (LocalTime start = CLINIC_OPEN; start.isBefore(CLINIC_CLOSE); start = start.plusMinutes(30)) {
                        LocalTime end = start.plusMinutes(30);
                        if (end.isAfter(CLINIC_CLOSE)) {
                            continue;
                        }
                        String key = targetDate + "|" + start;
                        if (existingKeys.contains(key)) {
                            continue;
                        }
                        DoctorSlot slot = new DoctorSlot();
                        slot.setDoctor(doctor);
                        slot.setUsername(doctor.getUsername());
                        slot.setDate(targetDate);
                        slot.setWorkDate(targetDate);
                        slot.setStartTime(start);
                        slot.setEndTime(end);
                        slot.setSize(1);
                        slot.setActive(true);
                        slot.setBook(false);
                        toCreate.add(slot);
                    }
                }

                if (!toCreate.isEmpty()) {
                    doctorSlotRepository.saveAll(toCreate);
                    log.info("Đã khởi tạo {} khung giờ 30 phút (07:30-20:00) cho bác sĩ {} trong {} ngày tới.",
                            toCreate.size(), doctor.getUsername(), SEED_DAYS_AHEAD);
                }
            }
        } catch (Exception e) {
            log.warn("Lưu ý khi khởi tạo bác sĩ mẫu và khung giờ cố định: {}", e.getMessage());
        }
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
