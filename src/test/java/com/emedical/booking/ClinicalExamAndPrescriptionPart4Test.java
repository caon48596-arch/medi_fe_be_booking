package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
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
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class ClinicalExamAndPrescriptionPart4Test {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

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
                .room_number("P.201")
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
    void guestAllergiesTriageDoctorView_OneRecordPerAppointment_AllergyOverride_FollowUpAndFees() throws Exception {
        Doctor docA = createDoctor("docA_p4", "Nội tổng quát");
        Doctor docB = createDoctor("docB_p4", "Nội tổng quát");
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        DoctorSlot slotA = createSlot(docA, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 0));

        // 1 & 4. Khách không đăng nhập khai báo dị ứng, cân nặng, triệu chứng nguy hiểm
        MvcResult guestBookRes = mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Nguyễn Văn Khách",
                                  "patientAge": 35,
                                  "weightKg": 58.5,
                                  "allergies": "Dị ứng Pênicillin, hải sản",
                                  "phone": "0912345001",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["khó thở", "ho"]
                                }
                                """.formatted(docA.getDoctor_id(), slotA.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientAllergies").value("Dị ứng Pênicillin, hải sản"))
                .andExpect(jsonPath("$.data.patientWeightKg").value(58.5))
                .andExpect(jsonPath("$.data.emergencyWarning").value(true))
                .andExpect(jsonPath("$.data.emergencySymptoms").value(containsString("khó thở")))
                .andReturn();
        long appId = objectMapper.readTree(guestBookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        MockHttpSession docASession = loginDoctorSession(docA.getUsername());
        MockHttpSession docBSession = loginDoctorSession(docB.getUsername());

        // Bác sĩ A nhìn thấy tuổi, cân nặng, dị ứng, triệu chứng, cảnh báo nguy hiểm
        mockMvc.perform(get("/api/doctor/{doctorId}/appointments", docA.getDoctor_id())
                        .session(docASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].patientAge").value(35))
                .andExpect(jsonPath("$.data[0].patientWeightKg").value(58.5))
                .andExpect(jsonPath("$.data[0].patientAllergies").value("Dị ứng Pênicillin, hải sản"))
                .andExpect(jsonPath("$.data[0].emergencyWarning").value(true))
                .andExpect(jsonPath("$.data[0].emergencySymptoms").value(containsString("khó thở")));

        // 2. Thiếu appointmentId -> 400
        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "diagnosis": "Viêm họng",
                                  "prescription": "Vitamin C"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("appointmentId")));

        // Bác sĩ B không được lập phiếu khám cho lịch hẹn của Bác sĩ A -> 403
        mockMvc.perform(post("/api/medical-records/create")
                        .session(docBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Khám hộ",
                                  "prescription": "Vitamin C"
                                }
                                """.formatted(appId)))
                .andExpect(status().isForbidden());

        // 3. Kê đơn trùng dị ứng (không phân biệt hoa thường / có dấu) mà chưa xác nhận -> 400 + disclaimer
        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Viêm phế quản",
                                  "prescription": "Uống PENICILLIN 500mg ngày 2 lần"
                                }
                                """.formatted(appId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("CẢNH BÁO DỊ ỨNG")))
                .andExpect(jsonPath("$.message").value(containsString("KHÔNG thay thế việc bác sĩ kiểm tra")));

        // 5. Ngày tái khám trước ngày khám -> 400
        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Viêm phế quản",
                                  "prescription": "Vitamin C",
                                  "followUpDate": "%s"
                                }
                                """.formatted(appId, tomorrow.minusDays(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Ngày tái khám")));

        // 6. Giá âm -> 400
        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Viêm phế quản",
                                  "prescription": "Vitamin C",
                                  "examFee": -50000
                                }
                                """.formatted(appId)))
                .andExpect(status().isBadRequest());

        // Lưu thành công khi xác nhận cảnh báo dị ứng, bỏ trống giá -> null (không tự bịa), có followUpDate hợp lệ
        MvcResult createRecRes = mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Viêm phế quản",
                                  "prescription": "Uống PENICILLIN 500mg ngày 2 lần",
                                  "confirmAllergyOverride": true,
                                  "followUpDate": "%s",
                                  "note": "Uống nhiều nước ấm"
                                }
                                """.formatted(appId, tomorrow.plusDays(7))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointmentId").value(appId))
                .andExpect(jsonPath("$.data.allergyWarningConfirmed").value(true))
                .andExpect(jsonPath("$.data.allergyWarningNote").value(containsString("KHÔNG thay thế việc bác sĩ kiểm tra")))
                .andExpect(jsonPath("$.data.followUpDate").value(tomorrow.plusDays(7).toString()))
                .andExpect(jsonPath("$.data.examFee").value(nullValue()))
                .andExpect(jsonPath("$.data.medicineFee").value(nullValue()))
                .andReturn();
        long recordId = objectMapper.readTree(createRecRes.getResponse().getContentAsString())
                .path("data").path("medical_id").asLong();

        // 2. Mỗi lịch hẹn chỉ 1 phiếu -> tạo phiếu thứ 2 cho cùng appointmentId bị chặn 400
        mockMvc.perform(post("/api/medical-records/create")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Phiếu trùng",
                                  "prescription": "Vitamin C"
                                }
                                """.formatted(appId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("chỉ được lập 1 phiếu")));

        // Bác sĩ B không được sửa phiếu của Bác sĩ A -> 403
        mockMvc.perform(put("/api/medical-records/update")
                        .session(docBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "diagnosis": "Sửa trái phép"
                                }
                                """.formatted(recordId)))
                .andExpect(status().isForbidden());

        // Bác sĩ A cập nhật giá khám và tiền thuốc -> lưu đúng giá
        mockMvc.perform(put("/api/medical-records/update")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "examFee": 150000,
                                  "medicineFee": 85000
                                }
                                """.formatted(recordId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.examFee").value(150000.0))
                .andExpect(jsonPath("$.data.medicineFee").value(85000.0));
    }

    @Test
    void parentAndPatient_CanOnlyViewAndPrintOwnMedicalRecords_OthersReturn403() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        MockHttpSession parentASession = registerAndLoginParent("pA_p4_" + suffix);
        MockHttpSession parentBSession = registerAndLoginParent("pB_p4_" + suffix);

        LocalDate todayVn = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        MvcResult childRes = mockMvc.perform(post("/api/children")
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Bé Sóc",
                                  "dateOfBirth": "%s",
                                  "gender": "Nữ",
                                  "weightKg": 15.0,
                                  "allergies": "Dị ứng Amoxicillin"
                                }
                                """.formatted(todayVn.minusYears(4))))
                .andExpect(status().isOk())
                .andReturn();
        long childId = objectMapper.readTree(childRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        Doctor pedDoc = createDoctor("doc_ped_p4", "Nhi");
        LocalDate tomorrow = todayVn.plusDays(1);
        DoctorSlot slot = createSlot(pedDoc, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));

        MvcResult bookRes = mockMvc.perform(post("/api/children/{id}/book", childId)
                        .session(parentASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt", "ho"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), slot.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andReturn();
        long appId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        MockHttpSession docSession = loginDoctorSession(pedDoc.getUsername());
        MvcResult recRes = mockMvc.perform(post("/api/medical-records/create")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Viêm họng cấp",
                                  "prescription": "Siro ho thảo dược 5ml x 2 lần/ngày",
                                  "followUpDate": "%s",
                                  "examFee": 120000,
                                  "medicineFee": 65000
                                }
                                """.formatted(appId, tomorrow.plusDays(5))))
                .andExpect(status().isOk())
                .andReturn();
        long recordId = objectMapper.readTree(recRes.getResponse().getContentAsString())
                .path("data").path("medical_id").asLong();

        // Phụ huynh A xem được phiếu của bé mình -> 200 OK
        mockMvc.perform(get("/api/medical-records/{id}", recordId).session(parentASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diagnosis").value("Viêm họng cấp"))
                .andExpect(jsonPath("$.data.examFee").value(120000.0))
                .andExpect(jsonPath("$.data.medicineFee").value(65000.0));

        mockMvc.perform(get("/api/medical-records/by-appointment/{appId}", appId).session(parentASession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.medical_id").value(recordId));

        // Phụ huynh B cố xem phiếu của Phụ huynh A -> 403 Forbidden
        mockMvc.perform(get("/api/medical-records/{id}", recordId).session(parentBSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/medical-records/read")
                        .param("medicalRecordId", String.valueOf(recordId))
                        .session(parentBSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/medical-records/by-appointment/{appId}", appId).session(parentBSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/medical-records/read").session(parentBSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // Kiểm tra sửa đơn thuốc từ thuốc an toàn sang Amoxicillin (trùng dị ứng của Bé Sóc):
        // Sửa đơn mà chưa xác nhận -> 400
        mockMvc.perform(put("/api/medical-records/update")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "prescription": "Amoxicillin 500mg - ngày 2 lần"
                                }
                                """.formatted(recordId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("CẢNH BÁO DỊ ỨNG")))
                .andExpect(jsonPath("$.message").value(containsString("KHÔNG thay thế việc bác sĩ kiểm tra")));

        // Sửa đơn có confirmAllergyOverride=true -> 200 OK và lưu lại việc xác nhận bỏ qua cảnh báo
        mockMvc.perform(put("/api/medical-records/update")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "prescription": "Amoxicillin 500mg - ngày 2 lần",
                                  "confirmAllergyOverride": true
                                }
                                """.formatted(recordId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergyWarningConfirmed").value(true))
                .andExpect(jsonPath("$.data.allergyWarningNote").value(containsString("KHÔNG thay thế việc bác sĩ kiểm tra")));
    }

    @Test
    void allergyMatching_IgnoresNonAllergyPhrases_AndDoesNotMatchInstructionsOrNote() throws Exception {
        Doctor doc = createDoctor("doc_allergy_edge", "Nội tổng quát");
        MockHttpSession docSession = loginDoctorSession(doc.getUsername());
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(2);

        // 1. Dị ứng ghi "không", "không có", "chưa rõ" (kể cả kèm dấu câu) -> không bao giờ báo khớp dù đơn thuốc có chữ "không"
        for (String nonAllergy : new String[] { "không", "không có", "chưa rõ", "không.", "không có!", "chưa rõ.", "N/A" }) {
            DoctorSlot slot = createSlot(doc, tomorrow, LocalTime.of(8, 0), LocalTime.of(9, 0));
            tomorrow = tomorrow.plusDays(1);
            MvcResult bookRes = mockMvc.perform(post("/api/appointment/public/book")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "patientName": "Khách Không Dị Ứng",
                                      "patientAge": 30,
                                      "allergies": "%s",
                                      "phone": "0912345111",
                                      "doctorId": %d,
                                      "slotId": %d,
                                      "symptoms": ["sốt"]
                                    }
                                    """.formatted(nonAllergy, doc.getDoctor_id(), slot.getDoctorSlot_Id())))
                    .andExpect(status().isOk())
                    .andReturn();
            long appId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                    .path("data").path("appoinments_id").asLong();

            mockMvc.perform(post("/api/medical-records/create")
                            .session(docSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "appointmentId": %d,
                                      "diagnosis": "Cảm cúm",
                                      "prescription": "Paracetamol 500mg - không uống lúc đói"
                                    }
                                    """.formatted(appId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.allergyWarningConfirmed").value(false));
        }

        // 2. Dị ứng "hải sản", đơn thuốc ghi "Paracetamol 500mg - uống sau ăn, kiêng hải sản" hoặc dùng dấu ": " và lời dặn "Kiêng ăn hải sản trong 3 ngày"
        // -> chỉ so tên thuốc trước dấu phân cách hướng dẫn, không khớp nhầm với hướng dẫn hay lời dặn -> 200 OK
        for (String prescriptionText : new String[] {
                "Paracetamol 500mg - uống sau ăn, kiêng hải sản",
                "Paracetamol 500mg: uống sau ăn, kiêng hải sản"
        }) {
            DoctorSlot seafoodSlot = createSlot(doc, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));
            tomorrow = tomorrow.plusDays(1);
            MvcResult seafoodBook = mockMvc.perform(post("/api/appointment/public/book")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "patientName": "Khách Dị Ứng Hải Sản",
                                      "patientAge": 28,
                                      "allergies": "hải sản",
                                      "phone": "0912345222",
                                      "doctorId": %d,
                                      "slotId": %d,
                                      "symptoms": ["ho"]
                                    }
                                    """.formatted(doc.getDoctor_id(), seafoodSlot.getDoctorSlot_Id())))
                    .andExpect(status().isOk())
                    .andReturn();
            long seafoodAppId = objectMapper.readTree(seafoodBook.getResponse().getContentAsString())
                    .path("data").path("appoinments_id").asLong();

            mockMvc.perform(post("/api/medical-records/create")
                            .session(docSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "appointmentId": %d,
                                      "diagnosis": "Viêm họng",
                                      "prescription": "%s",
                                      "note": "Kiêng ăn hải sản trong 3 ngày"
                                    }
                                    """.formatted(seafoodAppId, prescriptionText)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.allergyWarningConfirmed").value(false));
        }
    }
}