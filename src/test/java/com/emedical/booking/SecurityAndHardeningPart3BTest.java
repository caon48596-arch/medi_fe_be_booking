package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.emedical.booking.dto.UserDTO.OtpData;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAndHardeningPart3BTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserService userService;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private OtpService otpService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private AppoinmentRepository appoinmentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockHttpSession registerAndLoginParent(String username) throws Exception {
        otpService.clearRateLimits();
        String phone = "09" + String.format("%08d", Math.abs(username.hashCode() + (int) System.nanoTime()) % 100000000);
        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "fullName": "Phụ huynh %s",
                                  "phone": "%s",
                                  "email": "%s@test.vn",
                                  "password": "secret123",
                                  "confirmPassword": "secret123"
                                }
                                """.formatted(username, username, phone, username)))
                .andExpect(status().isOk());

        return loginUserSession(username, "secret123");
    }

    private MockHttpSession loginUserSession(String username, String password) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "%s"
                                }
                                """.formatted(username, password)))
                .andExpect(status().isOk());
        int otp = userService.getLoginOtp(username);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "otp": %d
                                }
                                """.formatted(username, otp)))
                .andExpect(status().isOk());
        return session;
    }

    private MockHttpSession loginDoctorSession(String username, String password) throws Exception {
        otpService.clearRateLimits();
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "%s"
                                }
                                """.formatted(username, password)))
                .andExpect(status().isOk());
        int otp = doctorService.getLoginOtp(username);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "otp": %d
                                }
                                """.formatted(username, otp)))
                .andExpect(status().isOk());
        return session;
    }

    private Doctor createDoctor(String prefix, String specialty) {
        String suffix = String.valueOf(System.nanoTime());
        return doctorRepository.save(Doctor.builder()
                .username(prefix + "_" + suffix)
                .email(prefix + "_" + suffix + "@antam.vn")
                .password(passwordEncoder.encode("pass123"))
                .specialty(specialty)
                .room_number("P.105")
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

    @Test
    void check1And2_ChildDobComputesAgeOnExamDate_IgnoresClientAge_AndBlocksFutureDob() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String parentUser = "p_dob_" + suffix;
        MockHttpSession parentSession = registerAndLoginParent(parentUser);
        LocalDate todayVn = LocalDate.now(AppoinmentService.CLINIC_ZONE);

        // 2. Chặn ngày sinh ở tương lai khi tạo & sửa
        mockMvc.perform(post("/api/children")
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Tương Lai",
                                  "dateOfBirth": "%s"
                                }
                                """.formatted(todayVn.plusDays(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("tương lai")));

        // Bé hiện tại 15 tuổi, 5 ngày nữa tròn 16 tuổi
        LocalDate dobTurning16In5Days = todayVn.minusYears(16).plusDays(5);
        MvcResult childRes = mockMvc.perform(post("/api/children")
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Sắp 16",
                                  "dateOfBirth": "%s",
                                  "gender": "Nam"
                                }
                                """.formatted(dobTurning16In5Days)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ageYears").value(15))
                .andReturn();
        long childId = objectMapper.readTree(childRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(put("/api/children/{id}", childId)
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "dateOfBirth": "%s"
                                }
                                """.formatted(todayVn.plusDays(2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("tương lai")));

        // 1. Khi đặt lịch có childProfileId, tuổi tính theo ngày khám và bỏ qua tuổi client gửi lên
        Doctor pedDoc = createDoctor("doc_ped_dob", "Nhi");
        Doctor intDoc = createDoctor("doc_int_dob", "Nội tổng quát");

        LocalDate examDayStill15 = todayVn.plusDays(2);
        LocalDate examDayTurns16 = todayVn.plusDays(10);

        DoctorSlot pedSlotDay2 = createSlot(pedDoc, examDayStill15, LocalTime.of(8, 0), LocalTime.of(9, 0));
        DoctorSlot intSlotDay2 = createSlot(intDoc, examDayStill15, LocalTime.of(8, 0), LocalTime.of(9, 0));
        DoctorSlot pedSlotDay10 = createSlot(pedDoc, examDayTurns16, LocalTime.of(9, 0), LocalTime.of(10, 0));
        DoctorSlot intSlotDay10 = createSlot(intDoc, examDayTurns16, LocalTime.of(9, 0), LocalTime.of(10, 0));

        // Client cố gửi patientAge=30 để đặt khoa Nội vào ngày khám bé mới 15 tuổi -> vẫn bị chặn 400!
        mockMvc.perform(post("/api/children/{id}/book", childId)
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientAge": 30,
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(intDoc.getDoctor_id(), intSlotDay2.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("dưới 16 tuổi")));

        // Client gửi patientAge=30 nhưng đặt khoa Nhi vào ngày bé 15 tuổi -> OK, DB lưu patientAge=15
        MvcResult bookRes = mockMvc.perform(post("/api/children/{id}/book", childId)
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientAge": 30,
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["ho"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedSlotDay2.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientAge").value(15))
                .andReturn();
        long appointmentId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        String parentPhone = userRepository.findByUsername(parentUser).orElseThrow().getPhone();

        // Đổi lịch sang ngày +10 (lúc này bé đã 16 tuổi):
        // Đổi sang bác sĩ Nhi -> bị chặn 400 vì ngày khám mới đã đủ 16 tuổi
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "%s",
                                  "newSlotId": %d
                                }
                                """.formatted(appointmentId, parentPhone, pedSlotDay10.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("từ 16 tuổi trở lên")));

        // Đổi sang bác sĩ Nội tổng quát vào ngày +10 -> 200 OK và cập nhật patientAge=16
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "%s",
                                  "newSlotId": %d
                                }
                                """.formatted(appointmentId, parentPhone, intSlotDay10.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientAge").value(16))
                .andExpect(jsonPath("$.data.doctorUsername").value(intDoc.getUsername()));
    }

    @Test
    void check3_PublicRegisterAlwaysForcesRoleUser_IgnoresClientRole() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String username = "attacker_" + suffix;

        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "fullName": "Attacker",
                                  "phone": "098%s",
                                  "email": "%s@test.vn",
                                  "password": "secret123",
                                  "confirmPassword": "secret123",
                                  "role": "ROLE_ADMIN"
                                }
                                """.formatted(username, suffix.substring(Math.max(0, suffix.length() - 7)), username)))
                .andExpect(status().isOk());

        User saved = userRepository.findByUsername(username).orElseThrow();
        assertEquals("ROLE_USER", saved.getRole());

        MockHttpSession session = loginUserSession(username, "secret123");
        mockMvc.perform(get("/api/admin/doctors").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    @SuppressWarnings("unchecked")
    void check4_OtpSecurity_NoOtpLeakedInResponse_Expires_LocksOnWrongAttempts_AndRateLimits() throws Exception {
        otpService.clearRateLimits();
        String suffix = String.valueOf(System.nanoTime());
        String username = "otp_sec_" + suffix;
        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "fullName": "OTP User",
                                  "phone": "097%s",
                                  "email": "%s@test.vn",
                                  "password": "secret123",
                                  "confirmPassword": "secret123"
                                }
                                """.formatted(username, suffix.substring(Math.max(0, suffix.length() - 7)), username)))
                .andExpect(status().isOk());

        // 1. Khi gửi mail không thành công / chưa bật SMTP, API KHÔNG trả OTP trong body hoặc message
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"secret123\"}".formatted(username)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requireOtp").value(true))
                .andExpect(jsonPath("$.data.otp").doesNotExist())
                .andReturn();
        Integer realOtp = userService.getLoginOtp(username);
        assertNotNull(realOtp);
        String body = loginRes.getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertFalse(body.contains(String.valueOf(realOtp)),
                "API không được trả mã OTP về response");

        // 2. OTP hết hạn -> bị từ chối
        Cache<String, OtpData> cache = (Cache<String, OtpData>) ReflectionTestUtils.getField(otpService, "otpFallbackCache");
        assertNotNull(cache);
        String userKey = OtpService.USER_SCOPE + ":" + username.toLowerCase(Locale.ROOT);
        String emailKey = OtpService.USER_SCOPE + ":" + (username + "@test.vn").toLowerCase(Locale.ROOT);
        OtpData expiredData = new OtpData(realOtp, System.currentTimeMillis() - 1000L, 0);
        cache.put(userKey, expiredData);
        cache.put(emailKey, expiredData);

        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, realOtp)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("hết hiệu lực")));

        // 3. Nhập sai OTP MAX_ATTEMPTS (5) lần -> khóa OTP, lần thứ 6 nhập đúng cũng bị chặn
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"secret123\"}".formatted(username)))
                .andExpect(status().isOk());
        Integer freshOtp = userService.getLoginOtp(username);
        assertNotNull(freshOtp);
        int wrongOtp = freshOtp == 111111 ? 222222 : 111111;

        for (int i = 0; i < OtpData.MAX_ATTEMPTS; i++) {
            mockMvc.perform(post("/api/auth/verify-login-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, wrongOtp)))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, freshOtp)))
                .andExpect(status().isBadRequest());

        // 4. Giới hạn gửi lại OTP: 5 lần/cửa sổ thành công, lần thứ 6 bị chặn
        // Đã gọi /login 2 lần ở trên -> gọi thêm 3 lần nữa để đủ 5 lần
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"%s\",\"password\":\"secret123\"}".formatted(username)))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"secret123\"}".formatted(username)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("quá 5 lần")));
    }

    @Test
    void check5_GuestLookupCancelReschedule_RequireMatchingPhoneNotJustId() throws Exception {
        Doctor pedDoc = createDoctor("doc_guest_sec", "Nhi");
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        DoctorSlot slot1 = createSlot(pedDoc, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 0));
        DoctorSlot slot2 = createSlot(pedDoc, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));

        MvcResult bookRes = mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé Khách",
                                  "patientAge": 6,
                                  "phone": "0912345678",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), slot1.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andReturn();
        long appId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        // Tra cứu sai SĐT hoặc thiếu SĐT -> 400
        mockMvc.perform(get("/api/appointment/public/lookup")
                        .param("appointmentId", String.valueOf(appId))
                        .param("phone", "0999888777"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/appointment/public/lookup")
                        .param("appointmentId", String.valueOf(appId))
                        .param("phone", ""))
                .andExpect(status().isBadRequest());

        // Hủy sai SĐT -> 400, trạng thái vẫn PENDING
        mockMvc.perform(post("/api/appointment/public/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0999888777"
                                }
                                """.formatted(appId)))
                .andExpect(status().isBadRequest());
        Appoinment afterWrongCancel = appoinmentRepository.findById(appId).orElseThrow();
        assertEquals("PENDING", afterWrongCancel.getStatus());

        // Đổi lịch sai SĐT -> 400, slot cũ vẫn giữ nguyên
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0999888777",
                                  "newSlotId": %d
                                }
                                """.formatted(appId, slot2.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest());
        Appoinment afterWrongReschedule = appoinmentRepository.findById(appId).orElseThrow();
        assertEquals(slot1.getDoctorSlot_Id(), afterWrongReschedule.getDoctorSlot_id());
    }

    @Test
    void check6_DoctorCanOnlyViewChildProfileAndAllergiesWithAppointment() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession parentSession = registerAndLoginParent("p_docview_" + suffix);
        LocalDate dob = LocalDate.now(AppoinmentService.CLINIC_ZONE).minusYears(4);

        MvcResult childRes = mockMvc.perform(post("/api/children")
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Tôm",
                                  "dateOfBirth": "%s",
                                  "allergies": "Dị ứng penicillin",
                                  "vaccinationNote": "Đủ mũi"
                                }
                                """.formatted(dob)))
                .andExpect(status().isOk())
                .andReturn();
        long childId = objectMapper.readTree(childRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        Doctor docWithApp = createDoctor("doc_has_child", "Nhi");
        Doctor docWithoutApp = createDoctor("doc_no_child", "Nhi");
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        DoctorSlot slot = createSlot(docWithApp, tomorrow, LocalTime.of(10, 0), LocalTime.of(11, 0));

        mockMvc.perform(post("/api/children/{id}/book", childId)
                        .session(parentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(docWithApp.getDoctor_id(), slot.getDoctorSlot_Id())))
                .andExpect(status().isOk());

        MockHttpSession docWithSession = loginDoctorSession(docWithApp.getUsername(), "pass123");
        MockHttpSession docWithoutSession = loginDoctorSession(docWithoutApp.getUsername(), "pass123");

        // Bác sĩ có lịch hẹn với bé -> xem được thông tin & dị ứng, nhưng không được sửa
        mockMvc.perform(get("/api/children/{id}", childId).session(docWithSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Bé Tôm"))
                .andExpect(jsonPath("$.data.allergies").value("Dị ứng penicillin"));

        mockMvc.perform(get("/api/children").session(docWithSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].allergies").value("Dị ứng penicillin"));

        mockMvc.perform(put("/api/children/{id}", childId)
                        .session(docWithSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allergies\":\"Không\"}"))
                .andExpect(status().isForbidden());

        // Bác sĩ KHÔNG có lịch hẹn với bé -> 403 Forbidden và danh sách trống
        mockMvc.perform(get("/api/children/{id}", childId).session(docWithoutSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/children").session(docWithoutSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0))
                .andExpect(content().string(not(containsString("penicillin"))));
    }
}