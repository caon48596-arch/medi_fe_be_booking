package com.emedical.booking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;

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

import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.User;

import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class BackendSolidApiContractTest {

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
    private ChildProfileRepository childProfileRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private UserService userService;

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
        childProfileRepository.deleteAll();
        doctorSlotRepository.deleteAll();
        userRepository.deleteAll();
        doctorRepository.deleteAll();
    }

    private MockHttpSession createAdminSession() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String adminUser = "admin_contract_" + suffix;
        userRepository.save(User.builder()
                .username(adminUser)
                .password(passwordEncoder.encode("adminpass123"))
                .email(adminUser + "@hospital.vn")
                .phone("090" + String.format("%07d", Math.abs(adminUser.hashCode()) % 10000000))
                .full_name("Admin Contract")
                .role("ROLE_ADMIN")
                .active(true)
                .build());
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"adminpass123\"}".formatted(adminUser)))
                .andExpect(status().isOk());
        int otp = userService.getLoginOtp(adminUser);
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/auth/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"otp\":%d}".formatted(adminUser, otp)))
                .andExpect(status().isOk());
        return session;
    }

    @Test
    void fullFrontendApiContract_AuthSlotsBookingCancelReassignAndMedicalRecords() throws Exception {
        // 1. Register Patient (FE contract: /user/register with confirePassword)
        MvcResult userRegRes = mockMvc.perform(post("/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "fe_patient",
                                  "fullName": "Bệnh Nhân FE",
                                  "phone": "0912345678",
                                  "email": "fe_patient@test.vn",
                                  "password": "secret123",
                                  "confirePassword": "secret123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.username").value("fe_patient"))
                .andReturn();
        long patientId = objectMapper.readTree(userRegRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 2. Patient 2-step Login + Session Cookie (OTP không lộ qua JSON response)
        mockMvc.perform(post("/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "fe_patient",
                                  "password": "secret123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requireOtp").value(true))
                .andExpect(jsonPath("$.data.otp").doesNotExist());

        int userOtp = userService.getLoginOtp("fe_patient");

        MockHttpSession userSession = new MockHttpSession();
        mockMvc.perform(post("/user/login")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "fe_patient",
                                  "otp": %d
                                }
                                """.formatted(userOtp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_USER"));

        // Verify /user/profile preserves field names (user_id, full_name, phone)
        mockMvc.perform(get("/user/profile").param("username", "fe_patient").session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user_id").value(patientId))
                .andExpect(jsonPath("$.data.full_name").value("Bệnh Nhân FE"));

        // 3. Register 2 Doctors in same specialty for slot & reassignment tests
        MockHttpSession adminSession = createAdminSession();
        MvcResult doc1Res = mockMvc.perform(post("/doctor/register")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_primary",
                                  "email": "doc1@hospital.vn",
                                  "password": "docpass",
                                  "confirmPassword": "docpass",
                                  "specialty": "Nội tổng quát",
                                  "room_number": "P.201",
                                  "price": 300000
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.doctor_id").isNumber())
                .andExpect(jsonPath("$.data.room_number").value("P.201"))
                .andReturn();
        long doc1Id = objectMapper.readTree(doc1Res.getResponse().getContentAsString())
                .path("data").path("doctor_id").asLong();

        MvcResult doc2Res = mockMvc.perform(post("/doctor/register")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_backup",
                                  "email": "doc2@hospital.vn",
                                  "password": "docpass",
                                  "confirmPassword": "docpass",
                                  "specialty": "Nội tổng quát",
                                  "room_number": "P.202",
                                  "price": 300000
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        long doc2Id = objectMapper.readTree(doc2Res.getResponse().getContentAsString())
                .path("data").path("doctor_id").asLong();

        // Doctor 2FA login via /doctor/verify-login-otp using email (OTP không lộ qua JSON response)
        mockMvc.perform(post("/doctor/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_primary",
                                  "password": "docpass"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requireOtp").value(true))
                .andExpect(jsonPath("$.data.otp").doesNotExist());
        int docOtp = doctorService.getLoginOtp("doc_primary");

        MockHttpSession docSession = new MockHttpSession();
        mockMvc.perform(post("/doctor/verify-login-otp")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "doc1@hospital.vn",
                                  "otp": %d
                                }
                                """.formatted(docOtp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_DOCTOR"));

        // 4. Create Doctor Slots (/doctor-slots/create) for both doctors
        String today = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1).toString();
        MvcResult slotsRes1 = mockMvc.perform(post("/doctor-slots/create")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "workdate": "%s",
                                  "startShift": "08:00:00",
                                  "endShift": "09:00:00",
                                  "durationMinutes": 30
                                }
                                """.formatted(doc1Id, today)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();

        JsonNode doc1SlotNode = objectMapper.readTree(slotsRes1.getResponse().getContentAsString())
                .path("data").get(0);
        long slot1Id = doc1SlotNode.hasNonNull("doctorSlot_Id")
                ? doc1SlotNode.get("doctorSlot_Id").asLong()
                : doc1SlotNode.get("DoctorSlot_Id").asLong();

        // Login doc_backup before creating doc2's slots (doctor can only manage own slots)
        mockMvc.perform(post("/doctor/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_backup",
                                  "password": "docpass"
                                }
                                """))
                .andExpect(status().isOk());
        int doc2OtpEarly = doctorService.getLoginOtp("doc_backup");
        MockHttpSession doc2Session = new MockHttpSession();
        mockMvc.perform(post("/doctor/verify-login-otp")
                        .session(doc2Session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_backup",
                                  "otp": %d
                                }
                                """.formatted(doc2OtpEarly)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/doctor-slots/create")
                        .session(doc2Session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "workdate": "%s",
                                  "startShift": "08:00:00",
                                  "endShift": "08:30:00",
                                  "durationMinutes": 30
                                }
                                """.formatted(doc2Id, today)))
                .andExpect(status().isOk());

        // Cross-doctor slot creation must be forbidden
        mockMvc.perform(post("/doctor-slots/create")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "workdate": "%s",
                                  "startShift": "09:00:00",
                                  "endShift": "09:30:00",
                                  "durationMinutes": 30
                                }
                                """.formatted(doc2Id, today)))
                .andExpect(status().isForbidden());

        // 5. Patient books slot (/user/booking) & verify double-booking prevention
        MvcResult bookingRes = mockMvc.perform(post("/user/booking")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "fe_patient",
                                  "specialty": "Nội tổng quát",
                                  "date": "%s",
                                  "startTime": "08:00",
                                  "slotId": %d,
                                  "reason": "Khám nội tổng quát định kỳ"
                                }
                                """.formatted(today, slot1Id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appoinments_id").isNumber())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long appointmentId = objectMapper.readTree(bookingRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        // Double booking same slot while occupied must fail cleanly with 400 + ResponseDTO(false, ...)
        mockMvc.perform(post("/user/booking")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "fe_patient",
                                  "date": "%s",
                                  "slotId": %d,
                                  "reason": "Đặt trùng slot"
                                }
                                """.formatted(today, slot1Id)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // 5b. Doctor confirms appointment -> CONFIRMED, completes exam -> COMPLETED & frees slot for re-booking
        mockMvc.perform(post("/doctor/{doctorId}/appointments/{appointmentId}/confirm", doc1Id, appointmentId)
                        .session(docSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));

        mockMvc.perform(post("/doctor/{doctorId}/appointments/{appointmentId}/complete", doc1Id, appointmentId)
                        .session(docSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Re-book the reopened slot -> PENDING again, then reject to test reassignment flow
        MvcResult rebookRes = mockMvc.perform(post("/user/booking")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "fe_patient",
                                  "specialty": "Nội tổng quát",
                                  "date": "%s",
                                  "startTime": "08:00",
                                  "slotId": %d,
                                  "reason": "Tái khám cùng khung giờ sau khi bác sĩ khám xong"
                                }
                                """.formatted(today, slot1Id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long secondAppointmentId = objectMapper.readTree(rebookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        // 6. Doctor rejects second appointment -> reassigned to doc_backup
        mockMvc.perform(post("/doctor/{doctorId}/appointments/{appointmentId}/reject", doc1Id, secondAppointmentId)
                        .session(docSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].status").value("REASSIGNED_PENDING"))
                .andExpect(jsonPath("$.data[0].doctorUsername").value("doc_backup"));

        // 7. Update & Cancel appointment (/appointment/update & /appointment/cancel/{id})
        mockMvc.perform(put("/appointment/update")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appoinmentId": %d,
                                  "reason": "Cập nhật triệu chứng mới"
                                }
                                """.formatted(secondAppointmentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reason").value("Cập nhật triệu chứng mới"));

        mockMvc.perform(post("/appointment/cancel/{id}", secondAppointmentId)
                        .session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // 8. Medical Records CRUD (/medical-records/*) by doc_backup (using existing doc2Session)
        MvcResult medCreateRes = mockMvc.perform(post("/medical-records/create")
                        .session(doc2Session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patient_id": %d,
                                  "doctorId": %d,
                                  "doctorUsername": "doc_backup",
                                  "appoinmentId": %d,
                                  "reason": "Đau ngực nhẹ",
                                  "diagnosis": "Theo dõi huyết áp",
                                  "treatment": "Nghỉ ngơi",
                                  "prescription": "Vitamin B",
                                  "note": "Tái khám sau 2 tuần"
                                }
                                """.formatted(patientId, doc2Id, secondAppointmentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.medical_id").isNumber())
                .andExpect(jsonPath("$.data.appointmentId").value(secondAppointmentId))
                .andExpect(jsonPath("$.data.patientName").value("Bệnh Nhân FE"))
                .andReturn();
        long medicalId = objectMapper.readTree(medCreateRes.getResponse().getContentAsString())
                .path("data").path("medical_id").asLong();

        // Verify IDOR protection: doc_primary cannot update doc_backup's medical record, and fe_patient cannot cancel doc_backup's or non-owned record
        mockMvc.perform(put("/medical-records/update")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "diagnosis": "Sửa trái phép"
                                }
                                """.formatted(medicalId)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/doctor/{doctorId}/appointments/{appointmentId}/reject", doc1Id, appointmentId)
                        .session(doc2Session))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/medical-records/read")
                        .session(doc2Session)
                        .param("medicalRecordId", String.valueOf(medicalId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(put("/medical-records/update")
                        .session(doc2Session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "diagnosis": "Ổn định huyết áp"
                                }
                                """.formatted(medicalId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diagnosis").value("Ổn định huyết áp"));

        mockMvc.perform(delete("/medical-records/delete/{id}", medicalId)
                        .session(doc2Session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void publicBookingAndReschedule_AtomicallySwapsSlots() throws Exception {
        // Register doctor & login
        MockHttpSession adminSession = createAdminSession();
        MvcResult docReg = mockMvc.perform(post("/doctor/register")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_resched",
                                  "email": "doc_resched@test.vn",
                                  "password": "docpass",
                                  "confirmPassword": "docpass",
                                  "specialty": "Nội tổng quát",
                                  "room_number": "P.203",
                                  "price": 300000
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        long docId = objectMapper.readTree(docReg.getResponse().getContentAsString())
                .path("data").path("doctor_id").asLong();

        mockMvc.perform(post("/doctor/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_resched",
                                  "password": "docpass"
                                }
                                """))
                .andExpect(status().isOk());
        int docOtp = doctorService.getLoginOtp("doc_resched");
        MockHttpSession docSession = new MockHttpSession();
        mockMvc.perform(post("/doctor/verify-login-otp")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_resched",
                                  "otp": %d
                                }
                                """.formatted(docOtp)))
                .andExpect(status().isOk());

        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        MvcResult slotsRes = mockMvc.perform(post("/doctor-slots/create")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "workdate": "%s",
                                  "startShift": "08:00",
                                  "endShift": "10:00",
                                  "durationMinutes": 60
                                }
                                """.formatted(docId, tomorrow)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();
        JsonNode slotsNode = objectMapper.readTree(slotsRes.getResponse().getContentAsString()).path("data");
        long slot1Id = slotsNode.get(0).path("doctorSlot_Id").asLong();
        long slot2Id = slotsNode.get(1).path("doctorSlot_Id").asLong();

        // Public book into slot 1
        MvcResult bookRes = mockMvc.perform(post("/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Khách Đổi Lịch",
                                  "phone": "0988777666",
                                  "specialty": "Nội tổng quát",
                                  "date": "%s",
                                  "startTime": "08:00",
                                  "slotId": %d,
                                  "reason": "Đau ngực"
                                }
                                """.formatted(tomorrow, slot1Id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appoinments_id").isNumber())
                .andReturn();
        long appointmentId = objectMapper.readTree(bookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        // Public reschedule to slot 2 via /api/appointment/public/reschedule
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0988777666",
                                  "newSlotId": %d
                                }
                                """.formatted(appointmentId, slot2Id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.doctorSlot_id").value(slot2Id))
                .andExpect(jsonPath("$.data.startTime").value("09:00:00"));

        // Verify slot 1 was released and slot 2 is booked
        org.junit.jupiter.api.Assertions.assertFalse(
                doctorSlotRepository.findByDoctorSlot_Id(slot1Id).orElseThrow().isBook());
        org.junit.jupiter.api.Assertions.assertTrue(
                doctorSlotRepository.findByDoctorSlot_Id(slot2Id).orElseThrow().isBook());
    }

    @Test
    void doctorSlotOwnership_BlocksCrossDoctorUpdateAndDelete_AndSpecialtyValidation() throws Exception {
        MockHttpSession regAdminSession = createAdminSession();
        mockMvc.perform(post("/doctor/register")
                        .session(regAdminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_invalid_spec",
                                  "email": "invalid_spec@test.vn",
                                  "password": "docpass",
                                  "confirmPassword": "docpass",
                                  "specialty": "Khoa Tim Mạch"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        MvcResult docARes = mockMvc.perform(post("/doctor/register")
                        .session(regAdminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_owner_a",
                                  "email": "owner_a@test.vn",
                                  "password": "docpass",
                                  "confirmPassword": "docpass",
                                  "specialty": "Nhi"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.specialty").value("Nhi"))
                .andExpect(jsonPath("$.data.price").doesNotExist())
                .andReturn();
        long docAId = objectMapper.readTree(docARes.getResponse().getContentAsString())
                .path("data").path("doctor_id").asLong();

        mockMvc.perform(post("/doctor/register")
                        .session(regAdminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_owner_b",
                                  "email": "owner_b@test.vn",
                                  "password": "docpass",
                                  "confirmPassword": "docpass",
                                  "specialty": "Nội tổng quát"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/doctor/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_owner_a",
                                  "password": "docpass"
                                }
                                """))
                .andExpect(status().isOk());
        int otpA = doctorService.getLoginOtp("doc_owner_a");
        MockHttpSession sessionA = new MockHttpSession();
        mockMvc.perform(post("/doctor/verify-login-otp")
                        .session(sessionA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_owner_a",
                                  "otp": %d
                                }
                                """.formatted(otpA)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/doctor/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_owner_b",
                                  "password": "docpass"
                                }
                                """))
                .andExpect(status().isOk());
        int otpB = doctorService.getLoginOtp("doc_owner_b");
        MockHttpSession sessionB = new MockHttpSession();
        mockMvc.perform(post("/doctor/verify-login-otp")
                        .session(sessionB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "doc_owner_b",
                                  "otp": %d
                                }
                                """.formatted(otpB)))
                .andExpect(status().isOk());

        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        MvcResult slotRes = mockMvc.perform(post("/doctor-slots/create")
                        .session(sessionA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "workdate": "%s",
                                  "startShift": "08:00",
                                  "endShift": "09:00",
                                  "durationMinutes": 60
                                }
                                """.formatted(docAId, tomorrow)))
                .andExpect(status().isOk())
                .andReturn();
        long slotAId = objectMapper.readTree(slotRes.getResponse().getContentAsString())
                .path("data").get(0).path("doctorSlot_Id").asLong();

        mockMvc.perform(put("/doctor-slots/update")
                        .session(sessionB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorSlotId": %d,
                                  "startShift": "08:15",
                                  "endShift": "09:00"
                                }
                                """.formatted(slotAId)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/doctor-slots/delete/{id}", slotAId)
                        .session(sessionB))
                .andExpect(status().isForbidden());

        // Legacy specialty doctor & slot preserved in DB, hidden from public API, blocked from new booking,
        // while ADMIN can manage slots of any doctor
        Doctor legacyDoc = doctorRepository.save(Doctor.builder()
                .username("doc_legacy_cardio")
                .email("legacy_cardio@test.vn")
                .password(passwordEncoder.encode("docpass"))
                .specialty("Khoa Tim Mạch")
                .active(true)
                .build());
        DoctorSlot legacySlot = new DoctorSlot();
        legacySlot.setDoctor(legacyDoc);
        legacySlot.setWorkDate(tomorrow);
        legacySlot.setDate(tomorrow);
        legacySlot.setStartTime(LocalTime.of(10, 0));
        legacySlot.setEndTime(LocalTime.of(11, 0));
        legacySlot.setActive(true);
        legacySlot.setBook(false);
        legacySlot = doctorSlotRepository.save(legacySlot);

        mockMvc.perform(get("/doctor/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.username=='doc_legacy_cardio')]").isEmpty())
                .andExpect(jsonPath("$.data[?(@.username=='doc_owner_a')]").isNotEmpty());

        mockMvc.perform(get("/doctor-slots/read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.doctorSlot_Id==" + legacySlot.getDoctorSlot_Id() + ")]").isEmpty())
                .andExpect(jsonPath("$.data[?(@.doctorSlot_Id==" + slotAId + ")]").isNotEmpty());

        mockMvc.perform(post("/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Khách Khoa Cũ",
                                  "phone": "0911222333",
                                  "specialty": "Khoa Tim Mạch",
                                  "date": "%s",
                                  "startTime": "10:00",
                                  "slotId": %d,
                                  "reason": "Đặt vào khoa cũ"
                                }
                                """.formatted(tomorrow, legacySlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // Login as ADMIN and verify Admin sees legacy doctor & can manage any doctor's slots
        userRepository.save(User.builder()
                .username("admin_test")
                .email("admin_test@antam.vn")
                .password(passwordEncoder.encode("adminpass"))
                .role("ROLE_ADMIN")
                .active(true)
                .build());
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "admin_test",
                                  "password": "adminpass"
                                }
                                """))
                .andExpect(status().isOk());
        int adminOtp = userService.getLoginOtp("admin_test");
        MockHttpSession adminSession = new MockHttpSession();
        mockMvc.perform(post("/auth/verify-login-otp")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "admin_test",
                                  "otp": %d
                                }
                                """.formatted(adminOtp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_ADMIN"));

        mockMvc.perform(get("/admin/doctors").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.username=='doc_legacy_cardio')]").isNotEmpty());

        MvcResult adminSlotRes = mockMvc.perform(post("/doctor-slots/create")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": %d,
                                  "workdate": "%s",
                                  "startShift": "14:00",
                                  "endShift": "15:00",
                                  "durationMinutes": 60
                                }
                                """.formatted(docAId, tomorrow)))
                .andExpect(status().isOk())
                .andReturn();
        long adminCreatedSlotId = objectMapper.readTree(adminSlotRes.getResponse().getContentAsString())
                .path("data").get(0).path("doctorSlot_Id").asLong();

        mockMvc.perform(put("/doctor-slots/update")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorSlotId": %d,
                                  "startShift": "14:15",
                                  "endShift": "15:00"
                                }
                                """.formatted(adminCreatedSlotId)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/doctor-slots/delete/{id}", adminCreatedSlotId)
                        .session(adminSession))
                .andExpect(status().isOk());
    }
}
