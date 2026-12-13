package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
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
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class DoctorHisWorkbenchTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private UserService userService;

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

    @Test
    void hisExamWorkflow_StartExamDraftFinalStructuredPrescriptionVitalsAndAllergyCheck() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession userSession = registerAndLoginUser("his_u_" + suffix);
        User patient = userRepository.findByUsername("his_u_" + suffix).orElseThrow();

        Doctor docA = createDoctor("his_docA", "Nội tổng quát");
        Doctor docB = createDoctor("his_docB", "Nội tổng quát");
        MockHttpSession docASession = loginDoctorSession(docA.getUsername());
        MockHttpSession docBSession = loginDoctorSession(docB.getUsername());

        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        DoctorSlot slot = createSlot(docA, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 0));

        MvcResult bookRes = mockMvc.perform(post("/api/user/booking")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "patientName": "Nguyễn Văn HIS",
                                  "patientAge": 40,
                                  "weightKg": 65.0,
                                  "allergies": "Amoxicillin",
                                  "phone": "0912345678",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt", "ho"]
                                }
                                """.formatted(patient.getUsername(), docA.getDoctor_id(), slot.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andReturn();
        long appId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        // Bác sĩ B không được bắt đầu khám cho lịch hẹn của Bác sĩ A -> 403
        mockMvc.perform(post("/api/doctor/{docId}/appointments/{appId}/start-exam",
                        docA.getDoctor_id(), appId)
                        .session(docBSession))
                .andExpect(status().isForbidden());

        // Bác sĩ A bấm Bắt đầu khám -> IN_PROGRESS + checkedInAt + examStartedAt
        mockMvc.perform(post("/api/doctor/{docId}/appointments/{appId}/start-exam",
                        docA.getDoctor_id(), appId)
                        .session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.checkedInAt", notNullValue()))
                .andExpect(jsonPath("$.data.examStartedAt", notNullValue()));

        // Lưu nháp (DRAFT) với sinh hiệu & chẩn đoán sơ bộ
        MvcResult draftRes = mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "recordStatus": "DRAFT",
                                  "diagnosis": "Theo dõi viêm họng",
                                  "vitalBpSystolic": 132,
                                  "vitalBpDiastolic": 84,
                                  "vitalHeartRate": 82,
                                  "vitalTemperature": 38.2,
                                  "vitalBloodSugar": 102,
                                  "vitalBloodSugarUnit": "mg/dL",
                                  "patientWeightKg": 65.0,
                                  "vitalHeightCm": 170
                                }
                                """.formatted(appId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recordStatus").value("DRAFT"))
                .andExpect(jsonPath("$.data.vitalBpSystolic").value(132))
                .andExpect(jsonPath("$.data.vitalTemperature").value(38.2))
                .andReturn();
        long recordId = objectMapper.readTree(draftRes.getResponse().getContentAsString())
                .path("data").path("medical_id").asLong();

        // Kê toa cấu trúc chứa Amoxicillin (trùng dị ứng) mà chưa xác nhận -> 400
        String conflictingItemsJson = """
                [{"drugName":"Amoxicillin 500mg","unit":"Viên","days":5,"morning":1,"noon":0,"afternoon":1,"evening":0,"totalQty":10,"usage":"Uống sau ăn"}]
                """.trim();
        mockMvc.perform(put("/api/medical-records/update")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "medical_recordId", recordId,
                                "recordStatus", "FINAL",
                                "diagnosis", "Viêm họng cấp",
                                "icdCode", "J02",
                                "prescriptionItemsJson", conflictingItemsJson,
                                "confirmAllergyOverride", false))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("CẢNH BÁO DỊ ỨNG")));

        // Xác nhận override dị ứng + đủ thông tin HIS + syncVitalsToHistory=true -> 200 OK
        mockMvc.perform(put("/api/medical-records/update")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.ofEntries(
                                java.util.Map.entry("medical_recordId", recordId),
                                java.util.Map.entry("recordStatus", "FINAL"),
                                java.util.Map.entry("diagnosis", "Viêm họng cấp"),
                                java.util.Map.entry("icdCode", "J02"),
                                java.util.Map.entry("secondaryDiagnosis", "Tăng huyết áp độ 1"),
                                java.util.Map.entry("clinicalNotes", "Họng đỏ, amidan sưng nhẹ"),
                                java.util.Map.entry("paraclinicalOrders", "Xét nghiệm máu (CTM)"),
                                java.util.Map.entry("prescriptionSource", "Toa mua tại quầy"),
                                java.util.Map.entry("prescriptionItemsJson", conflictingItemsJson),
                                java.util.Map.entry("treatment", "Kháng sinh + hạ sốt"),
                                java.util.Map.entry("note", "Uống nhiều nước ấm"),
                                java.util.Map.entry("disposition", "Hẹn tái khám"),
                                java.util.Map.entry("followUpDate", tomorrow.plusDays(7).toString()),
                                java.util.Map.entry("followUpNote", "Đo lại huyết áp"),
                                java.util.Map.entry("confirmAllergyOverride", true),
                                java.util.Map.entry("syncVitalsToHistory", true)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recordStatus").value("FINAL"))
                .andExpect(jsonPath("$.data.icdCode").value("J02"))
                .andExpect(jsonPath("$.data.secondaryDiagnosis").value("Tăng huyết áp độ 1"))
                .andExpect(jsonPath("$.data.paraclinicalOrders").value("Xét nghiệm máu (CTM)"))
                .andExpect(jsonPath("$.data.allergyWarningConfirmed").value(true))
                .andExpect(jsonPath("$.data.prescription").value(containsString("Amoxicillin 500mg")));

        // Hoàn tất khám -> COMPLETED + completedAt
        mockMvc.perform(post("/api/doctor/{docId}/appointments/{appId}/complete",
                        docA.getDoctor_id(), appId)
                        .session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.completedAt", notNullValue()));

        // Kiểm tra sinh hiệu đã đồng bộ vào lịch sử chỉ số sức khỏe bệnh nhân
        mockMvc.perform(get("/api/health-metrics").session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].systolicBp").value(132))
                .andExpect(jsonPath("$.data[0].bloodSugar").value(102.0));
    }

    @Test
    void patientHistoryApi_DateAndDepartmentFilters_AndStrictAntiIdor403() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession userASession = registerAndLoginUser("hist_uA_" + suffix);
        MockHttpSession userBSession = registerAndLoginUser("hist_uB_" + suffix);
        User userA = userRepository.findByUsername("hist_uA_" + suffix).orElseThrow();

        Doctor docA = createDoctor("hist_docA", "Nội tổng quát");
        Doctor docOther = createDoctor("hist_docOther", "Nội tổng quát");
        MockHttpSession docASession = loginDoctorSession(docA.getUsername());
        MockHttpSession docOtherSession = loginDoctorSession(docOther.getUsername());

        LocalDate today = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        LocalDate day1 = today.plusDays(1);
        LocalDate day2 = today.plusDays(5);

        DoctorSlot slot1 = createSlot(docA, day1, LocalTime.of(9, 0), LocalTime.of(10, 0));
        DoctorSlot slot2 = createSlot(docA, day2, LocalTime.of(10, 0), LocalTime.of(11, 0));

        MvcResult book1 = mockMvc.perform(post("/api/user/booking")
                        .session(userASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "patientName": "Nguyễn Lịch Sử",
                                  "patientAge": 35,
                                  "phone": "0912345678",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["ho"]
                                }
                                """.formatted(userA.getUsername(), docA.getDoctor_id(), slot1.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andReturn();
        long appId1 = objectMapper.readTree(book1.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Lần khám 1",
                                  "prescription": "Vitamin C 500mg"
                                }
                                """.formatted(appId1)))
                .andExpect(status().isOk());

        MvcResult book2 = mockMvc.perform(post("/api/user/booking")
                        .session(userASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "patientName": "Nguyễn Lịch Sử",
                                  "patientAge": 35,
                                  "phone": "0912345678",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["đau đầu"]
                                }
                                """.formatted(userA.getUsername(), docA.getDoctor_id(), slot2.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andReturn();
        long appId2 = objectMapper.readTree(book2.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Lần khám 2",
                                  "prescription": "Paracetamol 500mg"
                                }
                                """.formatted(appId2)))
                .andExpect(status().isOk());

        // Bác sĩ A xem toàn bộ lịch sử (mới nhất trên cùng)
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .param("appointmentId", String.valueOf(appId2))
                        .session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].diagnosis").value("Lần khám 2"))
                .andExpect(jsonPath("$.data[1].diagnosis").value("Lần khám 1"));

        // Lọc theo ngày from/to và khoa
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .param("appointmentId", String.valueOf(appId2))
                        .param("from", day2.toString())
                        .param("to", day2.toString())
                        .param("department", "Nội tổng quát")
                        .session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].diagnosis").value("Lần khám 2"));

        // Lọc khác khoa -> 0 bản ghi
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .param("appointmentId", String.valueOf(appId2))
                        .param("department", "Nhi")
                        .session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // Chống IDOR: Bác sĩ khác (không có lịch hẹn với bệnh nhân) -> 403 Forbidden
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .param("appointmentId", String.valueOf(appId2))
                        .session(docOtherSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .param("patientId", String.valueOf(userA.getUser_id()))
                        .session(docOtherSession))
                .andExpect(status().isForbidden());

        // Chống IDOR: Bệnh nhân khác -> 403 Forbidden
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .param("patientId", String.valueOf(userA.getUser_id()))
                        .session(userBSession))
                .andExpect(status().isForbidden());
    }
}
