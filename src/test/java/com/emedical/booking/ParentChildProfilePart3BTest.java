package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class ParentChildProfilePart3BTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserService userService;

    @Autowired
    private OtpService otpService;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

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

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "secret123"
                                }
                                """.formatted(username)))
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
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_USER"));
        return session;
    }

    private Doctor createDoctor(String prefix, String specialty) {
        String suffix = String.valueOf(System.nanoTime());
        return doctorRepository.save(Doctor.builder()
                .username(prefix + "_" + suffix)
                .email(prefix + "_" + suffix + "@antam.vn")
                .password(passwordEncoder.encode("pass123"))
                .specialty(specialty)
                .room_number("P.102")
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
    void parentChildProfiles_AutoCalculatesAge_Enforces403Ownership_AndPreservesGuestBooking() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession parentASession = registerAndLoginParent("parentA_" + suffix);
        MockHttpSession parentBSession = registerAndLoginParent("parentB_" + suffix);

        LocalDate todayVn = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        LocalDate dob5Years = todayVn.minusYears(5).minusDays(10);
        LocalDate dob7Months = todayVn.minusMonths(7);

        // 1. Phụ huynh A tạo hồ sơ bé 5 tuổi và bé 7 tháng tuổi -> tự tính tuổi từ ngày sinh
        MvcResult c1Res = mockMvc.perform(post("/api/children")
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Minh",
                                  "dateOfBirth": "%s",
                                  "gender": "Nam",
                                  "weightKg": 18.5,
                                  "allergies": "Không",
                                  "vaccinationNote": "Đủ mũi"
                                }
                                """.formatted(dob5Years)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ageYears").value(5))
                .andExpect(jsonPath("$.data.ageDisplay").value("5 tuổi"))
                .andReturn();
        long childAId = objectMapper.readTree(c1Res.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult c2Res = mockMvc.perform(post("/api/children")
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Bông",
                                  "dateOfBirth": "%s",
                                  "gender": "Nữ",
                                  "weightKg": 7.8
                                }
                                """.formatted(dob7Months)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ageYears").value(0))
                .andExpect(jsonPath("$.data.ageMonths").value(7))
                .andExpect(jsonPath("$.data.ageDisplay").value("7 tháng tuổi"))
                .andReturn();
        long infantAId = objectMapper.readTree(c2Res.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Phụ huynh A xem và sửa hồ sơ bé của mình -> 200 OK
        mockMvc.perform(get("/api/children").session(parentASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(put("/api/children/{id}", childAId)
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "weightKg": 19.2,
                                  "allergies": "Dị ứng tôm"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.weightKg").value(19.2))
                .andExpect(jsonPath("$.data.allergies").value("Dị ứng tôm"));

        // 2. Phụ huynh A đặt lịch cho bé 7 tháng tuổi
        Doctor pedDoc = createDoctor("doc_ped_3b", "Nhi");
        Doctor intDoc = createDoctor("doc_int_3b", "Nội tổng quát");
        LocalDate tomorrow = todayVn.plusDays(1);
        DoctorSlot pedSlot = createSlot(pedDoc, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 0));
        DoctorSlot pedSlot2 = createSlot(pedDoc, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));
        DoctorSlot intSlot = createSlot(intDoc, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 0));

        // Đặt bé vào khoa Nội tổng quát -> bị chặn 400
        mockMvc.perform(post("/api/children/{id}/book", infantAId)
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(intDoc.getDoctor_id(), intSlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("dưới 16 tuổi")));

        // Đặt bé vào khoa Nhi -> 200 OK và tự tính tuổi 0 tuổi 7 tháng + gắn childProfileId
        mockMvc.perform(post("/api/children/{id}/book", infantAId)
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt", "ho"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedSlot.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.childProfileId").value(infantAId))
                .andExpect(jsonPath("$.data.patientName").value("Bé Bông"))
                .andExpect(jsonPath("$.data.patientAge").value(0))
                .andExpect(jsonPath("$.data.patientAgeMonths").value(7));

        // 3. Phụ huynh B thử truy cập / sửa / xóa / đặt lịch bằng ID bé của Phụ huynh A -> PHẢI BỊ 403
        mockMvc.perform(get("/api/children/{id}", childAId).session(parentBSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/children/{id}", childAId)
                        .session(parentBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Đổi tên trái phép\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/children/{id}", childAId).session(parentBSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/children/{id}/book", childAId)
                        .session(parentBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedSlot2.getDoctorSlot_Id())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/user/booking")
                        .session(parentBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "childProfileId": %d,
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(childAId, pedDoc.getDoctor_id(), pedSlot2.getDoctorSlot_Id())))
                .andExpect(status().isForbidden());

        // 4. Khách chưa đăng nhập vẫn đặt lịch bình thường (không gắn childProfileId),
        // còn nếu cố gửi childProfileId mà chưa đăng nhập -> 403
        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Khách Không Đăng Nhập",
                                  "patientAge": 12,
                                  "phone": "0988777666",
                                  "childProfileId": %d,
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["ho"]
                                }
                                """.formatted(childAId, pedDoc.getDoctor_id(), pedSlot2.getDoctorSlot_Id())))
                .andExpect(status().isForbidden());

        MvcResult guestOk = mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Khách Không Đăng Nhập",
                                  "patientAge": 12,
                                  "phone": "0988777666",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["ho"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedSlot2.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientName").value("Khách Không Đăng Nhập"))
                .andReturn();
        JsonNode guestNode = objectMapper.readTree(guestOk.getResponse().getContentAsString()).path("data");
        // Verify guest booking succeeded cleanly
        org.junit.jupiter.api.Assertions.assertTrue(guestNode.path("appoinments_id").asLong() > 0);
    }
}