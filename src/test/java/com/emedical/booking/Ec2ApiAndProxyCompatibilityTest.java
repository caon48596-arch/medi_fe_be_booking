package com.emedical.booking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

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
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class Ec2ApiAndProxyCompatibilityTest {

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
    private ChildVaccinationRepository childVaccinationRepository;

    @Autowired
    private PatientHealthMetricRepository patientHealthMetricRepository;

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
        childVaccinationRepository.deleteAll();
        childProfileRepository.deleteAll();
        patientHealthMetricRepository.deleteAll();
        doctorSlotRepository.deleteAll();
        userRepository.deleteAll();
        doctorRepository.deleteAll();
    }

    @Test
    void healthCheckAndStaticFrontendAnd404JsonContract() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"));

        mockMvc.perform(get("/api/health")
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Host", "ec2-54-169-10-20.ap-southeast-1.compute.amazonaws.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.service").value("emedical-booking-backend"));

        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk());

        // Đường dẫn không tồn tại dưới nhóm public API trả về JSON 404 thay vì HTML lỗi
        mockMvc.perform(get("/api/auth/non-existent-endpoint"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));

        // Đường dẫn yêu cầu xác thực khi chưa đăng nhập trả về JSON 401 chuẩn ResponseDTO
        mockMvc.perform(get("/api/user/getuser/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void corsPreflightAllowsAnyEc2PublicIpAndDomainWithCredentials() throws Exception {
        String ec2IpOrigin = "http://54.169.123.45";
        mockMvc.perform(options("/api/user/login")
                        .header("Origin", ec2IpOrigin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ec2IpOrigin))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));

        String ec2DnsOrigin = "https://ec2-13-212-88-99.ap-southeast-1.compute.amazonaws.com";
        mockMvc.perform(options("/api/doctor/list")
                        .header("Origin", ec2DnsOrigin)
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ec2DnsOrigin))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    void fullApiPrefixFlowWorksBehindNginxReverseProxy() throws Exception {
        // 1. Đăng ký bệnh nhân qua /api/user/register
        MvcResult regRes = mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_patient",
                                  "fullName": "Bệnh Nhân EC2",
                                  "phone": "0909123456",
                                  "email": "ec2_patient@hospital.vn",
                                  "password": "password123",
                                  "confirePassword": "password123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        long patientId = objectMapper.readTree(regRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 2. Đăng nhập 2 bước qua /api/user/login & /api/user/verify-login-otp
        mockMvc.perform(post("/api/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_patient",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requireOtp").value(true))
                .andExpect(jsonPath("$.data.otp").doesNotExist());

        int otp = userService.getLoginOtp("ec2_patient");

        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/api/user/verify-login-otp")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_patient",
                                  "otp": %d
                                }
                                """.formatted(otp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_USER"));

        mockMvc.perform(get("/api/user/profile").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("ec2_patient"));

        // 3. Đăng ký bác sĩ (qua Admin) & tạo ca trực qua /api/doctor/* và /api/doctor-slots/*
        otpService.clearRateLimits();
        userRepository.save(User.builder()
                .username("ec2_admin")
                .password(passwordEncoder.encode("adminpass"))
                .email("ec2_admin@hospital.vn")
                .phone("0908887776")
                .full_name("EC2 Admin")
                .role("ROLE_ADMIN")
                .active(true)
                .build());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ec2_admin\",\"password\":\"adminpass\"}"))
                .andExpect(status().isOk());
        int adminOtp = userService.getLoginOtp("ec2_admin");
        MockHttpSession adminSession = new MockHttpSession();
        mockMvc.perform(post("/api/auth/verify-login-otp")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ec2_admin\",\"otp\":%d}".formatted(adminOtp)))
                .andExpect(status().isOk());

        MvcResult docRes = mockMvc.perform(post("/api/doctor/register")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_doctor",
                                  "email": "ec2_doc@hospital.vn",
                                  "password": "password123",
                                  "confirmPassword": "password123",
                                  "specialty": "Khoa Nội Tổng Quát",
                                  "room_number": "P.101",
                                  "price": 250000
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        long doctorId = objectMapper.readTree(docRes.getResponse().getContentAsString())
                .path("data").path("doctor_id").asLong();

        mockMvc.perform(post("/api/doctor/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_doctor",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isOk());
        int docOtp = doctorService.getLoginOtp("ec2_doctor");
        MockHttpSession docSession = new MockHttpSession();
        mockMvc.perform(post("/api/doctor/verify-login-otp")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_doctor",
                                  "otp": %d
                                }
                                """.formatted(docOtp)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/doctor/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        String today = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1).toString();
        MvcResult slotRes = mockMvc.perform(post("/api/doctor-slots/create")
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
                                """.formatted(doctorId, today)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andReturn();

        JsonNode slotNode = objectMapper.readTree(slotRes.getResponse().getContentAsString())
                .path("data").get(0);
        long slotId = slotNode.hasNonNull("doctorSlot_Id")
                ? slotNode.get("doctorSlot_Id").asLong()
                : slotNode.get("DoctorSlot_Id").asLong();

        mockMvc.perform(get("/api/doctor/ec2_doctor/slots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        // 4. Đặt lịch & tra cứu qua /api/user/booking, /api/appointment/read, /api/medical-records/*
        MvcResult ec2BookRes = mockMvc.perform(post("/api/user/booking")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_patient",
                                  "specialty": "Khoa Nội Tổng Quát",
                                  "date": "%s",
                                  "slotId": %d,
                                  "reason": "Khám tổng quát trên EC2"
                                }
                                """.formatted(today, slotId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long ec2AppointmentId = objectMapper.readTree(ec2BookRes.getResponse().getContentAsString())
                .path("data").path("appoinments_id").asLong();

        mockMvc.perform(post("/api/doctor/{doctorId}/appointments/{appointmentId}/confirm", doctorId, ec2AppointmentId)
                        .session(docSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));

        mockMvc.perform(get("/api/appointment/read")
                        .session(session)
                        .param("patientId", String.valueOf(patientId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(post("/api/medical-records/create")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "patient_id": %d,
                                  "doctorId": %d,
                                  "doctorUsername": "ec2_doctor",
                                  "reason": "Khám tổng quát",
                                  "diagnosis": "Sức khỏe tốt",
                                  "treatment": "Duy trì vận động",
                                  "prescription": "Vitamin tổng hợp"
                                }
                                """.formatted(ec2AppointmentId, patientId, doctorId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/user/logout")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "ec2_patient"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
