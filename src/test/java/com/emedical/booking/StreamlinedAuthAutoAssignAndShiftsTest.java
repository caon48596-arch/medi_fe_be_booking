package com.emedical.booking;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.ChildVaccinationRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.PatientHealthMetricRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.OtpService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class StreamlinedAuthAutoAssignAndShiftsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppoinmentRepository appoinmentRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private Medical_recordsRepository medicalRecordsRepository;

    @Autowired
    private ChildVaccinationRepository childVaccinationRepository;

    @Autowired
    private ChildProfileRepository childProfileRepository;

    @Autowired
    private PatientHealthMetricRepository patientHealthMetricRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private OtpService otpService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDb() {
        otpService.clearRateLimits();
        medicalRecordsRepository.deleteAll();
        appoinmentRepository.deleteAll();
        childVaccinationRepository.deleteAll();
        childProfileRepository.deleteAll();
        patientHealthMetricRepository.deleteAll();
        doctorSlotRepository.deleteAll();
        userRepository.deleteAll();
        doctorRepository.deleteAll();
    }

    private Doctor createDoctor(String username, String specialty) {
        return doctorRepository.save(Doctor.builder()
                .username(username)
                .email(username + "@hospital.vn")
                .password(passwordEncoder.encode("docpass123"))
                .specialty(specialty)
                .room_number("P.101")
                .active(true)
                .build());
    }

    private DoctorSlot createSlot(Doctor doctor, LocalDate date, LocalTime start, LocalTime end, boolean book) {
        DoctorSlot slot = new DoctorSlot();
        slot.setDoctor(doctor);
        slot.setDate(date);
        slot.setWorkDate(date);
        slot.setStartTime(start);
        slot.setEndTime(end);
        slot.setActive(true);
        slot.setBook(book);
        return doctorSlotRepository.save(slot);
    }

    private MockHttpSession loginDoctorViaPortal(String username) throws Exception {
        otpService.clearRateLimits();
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "docpass123",
                                  "portal": "DOCTOR"
                                }
                                """.formatted(username)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requireOtp").value(true));

        int otp = doctorService.getLoginOtp(username);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(username, otp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_DOCTOR"));
        return session;
    }

    @Test
    void patientRegisterWithoutEmail_DirectLoginWorks_AndDoctorPublicRegisterIsBlocked() throws Exception {
        // 1. Đăng ký bệnh nhân 1 chỉ có username + SĐT, email = ""
        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "patient_no_email_1",
                                  "phone": "0912345001",
                                  "email": "",
                                  "password": "secret123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        User p1 = userRepository.findByUsername("patient_no_email_1").orElseThrow();
        assertNull(p1.getEmail());
        assertEquals("patient_no_email_1", p1.getFull_name());

        // 2. Đăng ký bệnh nhân 2 cũng email = null -> không bị lỗi UNIQUE
        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "patient_no_email_2",
                                  "phone": "0912345002",
                                  "password": "secret123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Trùng SĐT bị chặn rõ ràng
        mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "patient_dup_phone",
                                  "phone": "0912345001",
                                  "password": "secret123"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // 3. Đăng nhập trực tiếp không cần OTP (bằng username hoặc SĐT)
        MockHttpSession patientSession = new MockHttpSession();
        mockMvc.perform(post("/api/auth/login")
                        .session(patientSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "0912345001",
                                  "password": "secret123",
                                  "portal": "PATIENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requireOtp").value(false))
                .andExpect(jsonPath("$.data.username").value("patient_no_email_1"))
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_USER"));

        mockMvc.perform(get("/api/user/profile").session(patientSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("patient_no_email_1"));

        // 4. Chặn đăng nhập cổng Bác sĩ bằng tài khoản ROLE_USER
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "patient_no_email_1",
                                  "password": "secret123",
                                  "portal": "DOCTOR"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        // 5. Chặn đăng ký bác sĩ công khai qua /doctor/register và /api/doctor/register
        mockMvc.perform(post("/doctor/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "rogue_doc",
                                  "email": "rogue@hospital.vn",
                                  "password": "docpass123",
                                  "confirmPassword": "docpass123",
                                  "specialty": "Nhi"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/doctor/register")
                        .session(patientSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "rogue_doc2",
                                  "email": "rogue2@hospital.vn",
                                  "password": "docpass123",
                                  "confirmPassword": "docpass123",
                                  "specialty": "Nhi"
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void doctorBatchSyncSlots_Enforces0730To2000_PreservesBooked_AndSupportsAllDurations() throws Exception {
        Doctor doc = createDoctor("doc_shift_mgr", "Nội tổng quát");
        MockHttpSession docSession = loginDoctorViaPortal("doc_shift_mgr");

        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);

        // Chặn tạo slot ngoài 07:30 - 20:00 (trước 07:30 hoặc sau 20:00)
        mockMvc.perform(post("/api/doctor-slots/batch-sync")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "dates": ["%s"],
                                  "durationMinutes": 30,
                                  "slots": [
                                    {"startTime": "07:00:00", "endTime": "07:30:00"}
                                  ]
                                }
                                """.formatted(doc.getDoctor_id(), tomorrow)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/doctor-slots/batch-sync")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "dates": ["%s"],
                                  "durationMinutes": 30,
                                  "slots": [
                                    {"startTime": "19:45:00", "endTime": "20:15:00"}
                                  ]
                                }
                                """.formatted(doc.getDoctor_id(), tomorrow)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // Tạo 1 slot đã có người đặt (BOOKED) ở khung 09:00-09:30 để kiểm chứng được giữ nguyên khi sync lại
        DoctorSlot bookedSlot = new DoctorSlot();
        bookedSlot.setDoctor(doc);
        bookedSlot.setDate(tomorrow);
        bookedSlot.setWorkDate(tomorrow);
        bookedSlot.setStartTime(LocalTime.of(9, 0));
        bookedSlot.setEndTime(LocalTime.of(9, 30));
        bookedSlot.setActive(true);
        bookedSlot.setBook(true);
        bookedSlot = doctorSlotRepository.save(bookedSlot);

        // Sync ca 30 phút buổi sáng + tối trong khung 07:30 - 20:00 (chỉ giữ 07:30-08:00 và 18:30-19:00)
        mockMvc.perform(post("/api/doctor-slots/batch-sync")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "dates": ["%s"],
                                  "durationMinutes": 30,
                                  "slots": [
                                    {"startTime": "07:30:00", "endTime": "08:00:00"},
                                    {"startTime": "18:30:00", "endTime": "19:00:00"},
                                    {"startTime": "19:30:00", "endTime": "20:00:00"}
                                  ]
                                }
                                """.formatted(doc.getDoctor_id(), tomorrow)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(3))
                .andExpect(jsonPath("$.data.preservedBookedCount").value(1));

        // Slot BOOKED ban đầu vẫn tồn tại và book=true
        assertTrue(doctorSlotRepository.findByDoctorSlot_Id(bookedSlot.getDoctorSlot_Id()).orElseThrow().isBook());

        // Sync lại bỏ 19:30-20:00 với duration 15 phút -> xóa unbooked cũ, giữ nguyên bookedSlot 09:00-09:30
        mockMvc.perform(post("/api/doctor-slots/batch-sync")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "dates": ["%s"],
                                  "durationMinutes": 15,
                                  "slots": [
                                    {"startTime": "07:30:00", "endTime": "07:45:00"},
                                    {"startTime": "19:45:00", "endTime": "20:00:00"}
                                  ]
                                }
                                """.formatted(doc.getDoctor_id(), tomorrow)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedCount").value(3))
                .andExpect(jsonPath("$.data.preservedBookedCount").value(1));

        List<DoctorSlot> afterSlots = doctorSlotRepository.findByDoctorId(doc.getDoctor_id());
        assertEquals(3, afterSlots.size()); // 09:00-09:30 (booked) + 2 slots 15m mới
    }

    @Test
    void mergedAvailableSlotsAndAutoAssign_PicksLeastLoadedDoctorInDepartment() throws Exception {
        Doctor docA = createDoctor("doc_load_a", "Nội tổng quát");
        Doctor docB = createDoctor("doc_load_b", "Nội tổng quát");
        Doctor docNhi = createDoctor("doc_peds_c", "Nhi");

        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);

        // Cả docA và docB mở chung khung 08:00-08:30; docNhi mở 08:00-08:30 cho khoa Nhi
        DoctorSlot slotA08 = createSlot(docA, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), false);
        createSlot(docB, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), false);
        createSlot(docNhi, tomorrow, LocalTime.of(8, 0), LocalTime.of(8, 30), false);

        // Tạo sẵn 1 lịch hẹn trong ngày cho docA để docA bận hơn docB
        DoctorSlot slotAExtra = createSlot(docA, tomorrow, LocalTime.of(10, 0), LocalTime.of(10, 30), true);
        appoinmentRepository.save(Appoinment.builder()
                .doctor(docA)
                .doctor_id(docA.getDoctor_id())
                .doctorUsername(docA.getUsername())
                .doctorSlot(slotAExtra)
                .doctorSlot_id(slotAExtra.getDoctorSlot_Id())
                .patientName("Khách Sớm")
                .patientAge(30)
                .phone("0901112233")
                .date(tomorrow)
                .startTime(LocalTime.of(10, 0))
                .status("CONFIRMED")
                .active(true)
                .build());

        // 1. API công khai trả khung giờ gộp theo khoa Nội tổng quát -> 08:00-08:30 có availableCount = 2 (KHÔNG trộn khoa Nhi)
        mockMvc.perform(get("/api/doctor-slots/available")
                        .param("department", "Nội tổng quát")
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].startTime").value("08:00:00"))
                .andExpect(jsonPath("$.data[0].endTime").value("08:30:00"))
                .andExpect(jsonPath("$.data[0].availableCount").value(2))
                .andExpect(jsonPath("$.data[0].session").value("MORNING"));

        // 2. Bệnh nhân đặt lịch chỉ gửi department + date + startTime (KHÔNG truyền doctorId hay slotId)
        MvcResult bookRes = mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Nguyễn Văn Tùng",
                                  "patientAge": 34,
                                  "phone": "0919998877",
                                  "department": "Nội tổng quát",
                                  "date": "%s",
                                  "startTime": "08:00:00",
                                  "reason": "Đau đầu nhẹ"
                                }
                                """.formatted(tomorrow)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        JsonNode bookedData = objectMapper.readTree(bookRes.getResponse().getContentAsString()).path("data");
        assertNotNull(bookedData.path("appoinments_id").asText());
        // Phải tự động ưu tiên gán cho docB (vì docB có 0 ca, docA đã có 1 ca)
        assertEquals("doc_load_b", bookedData.path("doctorUsername").asText());

        // Slot của docA lúc 08:00 vẫn còn trống; số chỗ trống giảm từ 2 xuống 1
        assertTrue(!doctorSlotRepository.findByDoctorSlot_Id(slotA08.getDoctorSlot_Id()).orElseThrow().isBook());
        mockMvc.perform(get("/api/doctor-slots/available")
                        .param("department", "Nội tổng quát")
                        .param("date", tomorrow.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].availableCount", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data[0].availableCount").value(1));
    }
}
