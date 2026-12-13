package com.emedical.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.EmailService;
import com.emedical.booking.service.FollowUpReminderScheduler;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

@SpringBootTest
@AutoConfigureMockMvc
class VaccinationAndAdultHealthPart3CTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private Medical_recordsRepository medicalRecordsRepository;

    @Autowired
    private UserService userService;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private OtpService otpService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Doctor createDoctor(String prefix, String specialty) {
        String suffix = String.valueOf(System.nanoTime());
        return doctorRepository.save(Doctor.builder()
                .username(prefix + "_" + suffix)
                .email(prefix + "_" + suffix + "@antam.vn")
                .password(passwordEncoder.encode("pass123"))
                .specialty(specialty)
                .room_number("P.301")
                .active(true)
                .build());
    }

    private DoctorSlot createSlot(Doctor doctor, LocalDate date, LocalTime start, LocalTime end) {
        DoctorSlot slot = new DoctorSlot();
        slot.setDoctor(doctor);
        slot.setDate(date);
        slot.setWorkDate(date);
        slot.setStartTime(start);
        slot.setEndTime(end);
        slot.setActive(true);
        slot.setBook(false);
        return doctorSlotRepository.save(slot);
    }

    private MockHttpSession loginDoctorSession(String username) throws Exception {
        otpService.clearRateLimits();
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"pass123\"}".formatted(username)))
                .andExpect(status().isOk());
        int otp = doctorService.getLoginOtp(username);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, otp)))
                .andExpect(status().isOk());
        return session;
    }

    private MockHttpSession registerAndLoginUser(String username) throws Exception {
        otpService.clearRateLimits();
        String phone = "09" + String.format("%08d", Math.abs(username.hashCode() + (int) System.nanoTime()) % 100000000);
        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "fullName": "Bệnh nhân %s",
                                  "phone": "%s",
                                  "email": "%s@test.vn",
                                  "password": "secret123",
                                  "confirmPassword": "secret123"
                                }
                                """.formatted(username, username, phone, username)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"secret123\"}".formatted(username)))
                .andExpect(status().isOk());
        int otp = userService.getLoginOtp(username);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, otp)))
                .andExpect(status().isOk());
        return session;
    }

    private MockHttpSession createAndLoginAdmin(String username) throws Exception {
        otpService.clearRateLimits();
        userRepository.save(User.builder()
                .username(username)
                .full_name("Admin " + username)
                .email(username + "@antam.vn")
                .phone("0900000111")
                .password(passwordEncoder.encode("adminPass123"))
                .role("ROLE_ADMIN")
                .active(true)
                .build());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"adminPass123\"}".formatted(username)))
                .andExpect(status().isOk());
        int otp = userService.getLoginOtp(username);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, otp)))
                .andExpect(status().isOk());
        return session;
    }

    @Test
    void childVaccination_StartsEmpty_ManualEntryByParentDoctorAdmin_Strict403() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession parentASession = registerAndLoginUser("vac_pA_" + suffix);
        MockHttpSession parentBSession = registerAndLoginUser("vac_pB_" + suffix);
        MockHttpSession adminSession = createAndLoginAdmin("vac_admin_" + suffix);

        LocalDate todayVn = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        MvcResult childRes = mockMvc.perform(post("/api/children")
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Bông",
                                  "dateOfBirth": "%s",
                                  "gender": "Nữ",
                                  "weightKg": 11.5
                                }
                                """.formatted(todayVn.minusYears(2))))
                .andExpect(status().isOk())
                .andReturn();
        long childId = objectMapper.readTree(childRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Chưa tự bịa lịch tiêm -> danh sách rỗng ban đầu
        mockMvc.perform(get("/api/children/{id}/vaccinations", childId).session(parentASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // Phụ huynh A tự nhập mũi tiêm -> 200 OK
        MvcResult createVacRes = mockMvc.perform(post("/api/children/{id}/vaccinations", childId)
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vaccineName": "6 trong 1 (Hexaxim)",
                                  "doseNumber": "Mũi 1",
                                  "scheduledDate": "%s",
                                  "status": "PLANNED",
                                  "notes": "Tiêm tại phòng khám"
                                }
                                """.formatted(todayVn.plusDays(3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vaccineName").value("6 trong 1 (Hexaxim)"))
                .andExpect(jsonPath("$.data.status").value("PLANNED"))
                .andReturn();
        long vacId = objectMapper.readTree(createVacRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Phụ huynh B cố xem/thêm/sửa/xóa -> 403 Forbidden
        mockMvc.perform(get("/api/children/{id}/vaccinations", childId).session(parentBSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/children/{id}/vaccinations", childId)
                        .session(parentBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vaccineName\":\"Cúm\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/children/{id}/vaccinations/{vacId}", childId, vacId)
                        .session(parentBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DONE\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/children/{id}/vaccinations/{vacId}", childId, vacId)
                        .session(parentBSession))
                .andExpect(status().isForbidden());

        Doctor docA = createDoctor("vac_docA", "Nhi");
        Doctor docB = createDoctor("vac_docB", "Nhi");
        MockHttpSession docASession = loginDoctorSession(docA.getUsername());
        MockHttpSession docBSession = loginDoctorSession(docB.getUsername());

        // Bác sĩ chưa có lịch hẹn với bé -> 403 Forbidden
        mockMvc.perform(get("/api/children/{id}/vaccinations", childId).session(docASession))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/children/{id}/vaccinations", childId)
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vaccineName\":\"Cúm\"}"))
                .andExpect(status().isForbidden());

        // Đặt lịch cho bé với Bác sĩ A
        DoctorSlot slotA = createSlot(docA, todayVn.plusDays(1), LocalTime.of(8, 0), LocalTime.of(9, 0));
        mockMvc.perform(post("/api/children/{id}/book", childId)
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(docA.getDoctor_id(), slotA.getDoctorSlot_Id())))
                .andExpect(status().isOk());

        // Bác sĩ A có lịch hẹn -> xem, thêm, cập nhật mũi tiêm -> 200 OK
        mockMvc.perform(get("/api/children/{id}/vaccinations", childId).session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(put("/api/children/{id}/vaccinations/{vacId}", childId, vacId)
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status": "DONE",
                                  "administeredDate": "%s"
                                }
                                """.formatted(todayVn)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"));

        // Bác sĩ B không có lịch hẹn với bé -> vẫn 403 Forbidden
        mockMvc.perform(get("/api/children/{id}/vaccinations", childId).session(docBSession))
                .andExpect(status().isForbidden());

        // Admin xem, thêm và xóa -> 200 OK
        MvcResult adminAddRes = mockMvc.perform(post("/api/children/{id}/vaccinations", childId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vaccineName": "Cúm mùa",
                                  "doseNumber": "Mũi nhắc"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        long adminVacId = objectMapper.readTree(adminAddRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(delete("/api/children/{id}/vaccinations/{vacId}", childId, adminVacId)
                        .session(adminSession))
                .andExpect(status().isOk());
    }

    @Test
    void adultHealthMetrics_CreateHistoryAndDoctorAccess_Strict403() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession userASession = registerAndLoginUser("adult_uA_" + suffix);
        MockHttpSession userBSession = registerAndLoginUser("adult_uB_" + suffix);
        User userA = userRepository.findByUsername("adult_uA_" + suffix).orElseThrow();

        // Bệnh nhân người lớn ghi huyết áp & đường huyết -> 200 OK
        MvcResult createMetricRes = mockMvc.perform(post("/api/health-metrics")
                        .session(userASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "systolicBp": 128,
                                  "diastolicBp": 82,
                                  "bloodSugar": 98.5,
                                  "bloodSugarUnit": "mg/dL",
                                  "measurementContext": "Buổi sáng lúc đói",
                                  "note": "Ổn định"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.systolicBp").value(128))
                .andExpect(jsonPath("$.data.diastolicBp").value(82))
                .andExpect(jsonPath("$.data.bloodSugar").value(98.5))
                .andReturn();
        long metricId = objectMapper.readTree(createMetricRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Xem lịch sử của mình -> 200 OK
        mockMvc.perform(get("/api/health-metrics").session(userASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        // User B không được xem hoặc xóa chỉ số của User A -> 403 Forbidden
        mockMvc.perform(get("/api/health-metrics/patient/{id}", userA.getUser_id()).session(userBSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/health-metrics/{id}", metricId).session(userBSession))
                .andExpect(status().isForbidden());

        Doctor docA = createDoctor("adult_docA", "Nội tổng quát");
        Doctor docB = createDoctor("adult_docB", "Nội tổng quát");
        MockHttpSession docASession = loginDoctorSession(docA.getUsername());
        MockHttpSession docBSession = loginDoctorSession(docB.getUsername());

        // Bác sĩ không được tự POST chỉ số thay bệnh nhân -> 403
        mockMvc.perform(post("/api/health-metrics")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systolicBp\":120,\"diastolicBp\":80}"))
                .andExpect(status().isForbidden());

        // Bác sĩ chưa có lịch hẹn với User A -> 403 Forbidden
        mockMvc.perform(get("/api/health-metrics/patient/{id}", userA.getUser_id()).session(docASession))
                .andExpect(status().isForbidden());

        // User A đặt lịch hẹn với Bác sĩ A
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        DoctorSlot slotA = createSlot(docA, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));
        mockMvc.perform(post("/api/user/booking")
                        .session(userASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "patientName": "Nguyễn Người Lớn",
                                  "patientAge": 45,
                                  "phone": "0912345678",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["đau đầu"]
                                }
                                """.formatted(userA.getUsername(), docA.getDoctor_id(), slotA.getDoctorSlot_Id())))
                .andExpect(status().isOk());

        // Bác sĩ A có lịch hẹn -> xem được lịch sử huyết áp & đường huyết của User A -> 200 OK
        mockMvc.perform(get("/api/health-metrics/patient/{id}", userA.getUser_id()).session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].systolicBp").value(128))
                .andExpect(jsonPath("$.data[0].bloodSugar").value(98.5));

        // Bác sĩ B không có lịch hẹn -> vẫn 403 Forbidden
        mockMvc.perform(get("/api/health-metrics/patient/{id}", userA.getUser_id()).session(docBSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void followUpDisplayAndReminderEmail_SendsOnceAndPreventsDuplicates() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession userASession = registerAndLoginUser("fu_uA_" + suffix);
        MockHttpSession userBSession = registerAndLoginUser("fu_uB_" + suffix);
        User userA = userRepository.findByUsername("fu_uA_" + suffix).orElseThrow();

        Doctor docA = createDoctor("fu_docA", "Nội tổng quát");
        MockHttpSession docASession = loginDoctorSession(docA.getUsername());

        LocalDate todayVn = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        LocalDate tomorrowVn = todayVn.plusDays(1);
        DoctorSlot slotA = createSlot(docA, tomorrowVn, LocalTime.of(9, 0), LocalTime.of(10, 0));

        MvcResult bookRes = mockMvc.perform(post("/api/user/booking")
                        .session(userASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "patientName": "Trần Tái Khám",
                                  "patientAge": 50,
                                  "phone": "0912345888",
                                  "email": "%s@test.vn",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["mệt mỏi"]
                                }
                                """.formatted(userA.getUsername(), userA.getUsername(), docA.getDoctor_id(), slotA.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andReturn();
        long appId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        LocalDate followUpTomorrow = todayVn.plusDays(1);
        MvcResult recRes = mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Tăng huyết áp nhẹ",
                                  "prescription": "Amlodipine 5mg - uống sáng 1 viên",
                                  "followUpDate": "%s"
                                }
                                """.formatted(appId, followUpTomorrow)))
                .andExpect(status().isOk())
                .andReturn();
        long recordId = objectMapper.readTree(recRes.getResponse().getContentAsString())
                .path("data").path("medical_id").asLong();

        // User A xem được lịch tái khám của mình, User B không thấy
        mockMvc.perform(get("/api/health-metrics/follow-ups").session(userASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].followUpDate").value(followUpTomorrow.toString()))
                .andExpect(jsonPath("$.data[0].followUpReminderSent").value(false));

        mockMvc.perform(get("/api/health-metrics/follow-ups").session(userBSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // Kiểm tra scheduler gửi email nhắc lịch tái khám đúng 1 lần và không gửi trùng
        JavaMailSender mockMailSender = mock(JavaMailSender.class);
        when(mockMailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        EmailService configuredEmailService = new EmailService(mockMailSender);
        ReflectionTestUtils.setField(configuredEmailService, "mailEnabled", true);
        ReflectionTestUtils.setField(configuredEmailService, "fallbackOnError", true);
        ReflectionTestUtils.setField(configuredEmailService, "mailHost", "smtp.gmail.com");
        ReflectionTestUtils.setField(configuredEmailService, "mailPort", 587);
        ReflectionTestUtils.setField(configuredEmailService, "mailUsername", "clinic@antam.vn");
        ReflectionTestUtils.setField(configuredEmailService, "mailPassword", "app-password");
        ReflectionTestUtils.setField(configuredEmailService, "smtpAuth", true);
        ReflectionTestUtils.setField(configuredEmailService, "smtpStarttls", true);
        ReflectionTestUtils.setField(configuredEmailService, "mailFrom", "clinic@antam.vn");
        ReflectionTestUtils.setField(configuredEmailService, "mailFromName", "Phòng khám Đa khoa An Tâm");

        FollowUpReminderScheduler scheduler = new FollowUpReminderScheduler(
                medicalRecordsRepository,
                userRepository,
                configuredEmailService);

        int firstRunSent = scheduler.sendUpcomingFollowUpReminders();
        assertTrue(firstRunSent >= 1);
        verify(mockMailSender, times(firstRunSent)).send(any(MimeMessage.class));

        Medical_records updated = medicalRecordsRepository.findById(recordId).orElseThrow();
        assertTrue(updated.isFollowUpReminderSent());
        assertNotNull(updated.getFollowUpReminderSentAt());

        // Chạy lần 2 -> không gửi trùng nữa
        int secondRunSent = scheduler.sendUpcomingFollowUpReminders();
        assertEquals(0, secondRunSent);
        verify(mockMailSender, times(firstRunSent)).send(any(MimeMessage.class));
    }
}
