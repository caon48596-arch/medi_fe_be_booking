package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.ClinicDepartmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.ClinicCatalogService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class ClinicCatalogApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ClinicDepartmentRepository departmentRepository;

    @Autowired
    private ClinicCatalogService clinicCatalogService;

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
    void setup() {
        otpService.clearRateLimits();
        departmentRepository.deleteAll();
        clinicCatalogService.seedDefaultCatalogIfEmpty();
    }

    @Test
    void publicCatalogTreeAndSuggestDepartment_WorksWithoutLogin_AndNeverDiagnoses() throws Exception {
        mockMvc.perform(get("/api/catalog/tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.departments.length()").value(2))
                .andExpect(jsonPath("$.data.departments[0].name").value("Nội tổng quát"))
                .andExpect(jsonPath("$.data.departments[0].diseases.length()").value(5))
                .andExpect(jsonPath("$.data.departments[1].name").value("Nhi"))
                .andExpect(jsonPath("$.data.departments[1].diseases.length()").value(5))
                .andExpect(jsonPath("$.data.emergencySymptoms.length()").value(10))
                .andExpect(jsonPath("$.data.disclaimer").value(containsString("KHÔNG tự chẩn đoán bệnh")));

        // Gợi ý Nội tổng quát, tuyệt đối không trả tên bệnh ("Tiểu đường")
        mockMvc.perform(post("/api/catalog/suggest-department")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symptoms": ["khát nhiều", "tiểu nhiều", "sụt cân"],
                                  "freeText": ""
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedDepartment").value("Nội tổng quát"))
                .andExpect(jsonPath("$.data.hasEmergencyWarning").value(false))
                .andExpect(jsonPath("$.data.disclaimer").value(containsString("Bác sĩ mới là người")))
                .andExpect(content().string(not(containsString("Tiểu đường"))));

        // Gợi ý Nhi, tuyệt đối không trả tên bệnh ("Tay chân miệng")
        mockMvc.perform(post("/api/catalog/suggest-department")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symptoms": ["loét miệng", "nổi mụn nước ở tay, chân"],
                                  "freeText": ""
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedDepartment").value("Nhi"))
                .andExpect(jsonPath("$.data.hasEmergencyWarning").value(false))
                .andExpect(content().string(not(containsString("Tay chân miệng"))));

        // Cảnh báo dấu hiệu nguy hiểm mới & cũ (không cần đăng nhập)
        mockMvc.perform(post("/api/catalog/suggest-department")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "symptoms": ["thở rút lõm ngực", "bỏ bú hoặc không uống được"],
                                  "freeText": "bé đau bụng dữ dội"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasEmergencyWarning").value(true))
                .andExpect(jsonPath("$.data.matchedEmergencySymptoms", hasItem("thở rút lõm ngực")))
                .andExpect(jsonPath("$.data.matchedEmergencySymptoms", hasItem("bỏ bú hoặc không uống được")))
                .andExpect(jsonPath("$.data.matchedEmergencySymptoms", hasItem("đau bụng dữ dội")))
                .andExpect(jsonPath("$.data.emergencyMessage").value(containsString("cấp cứu ngay")));
    }

    @Test
    void adminCatalogCrud_RequiresAdminRole_AndAllowsAdminCreateUpdateDelete() throws Exception {
        // 1. Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/admin/catalog/tree"))
                .andExpect(status().isUnauthorized());

        // 2. Tạo user ROLE_USER, doctor ROLE_DOCTOR, admin ROLE_ADMIN
        String suffix = String.valueOf(System.nanoTime());
        String userName = "cat_user_" + suffix;
        String docName = "cat_doc_" + suffix;
        String adminName = "cat_admin_" + suffix;

        userRepository.save(User.builder()
                .username(userName)
                .email(userName + "@test.vn")
                .password(passwordEncoder.encode("pass123"))
                .role("ROLE_USER")
                .active(true)
                .build());
        doctorRepository.save(Doctor.builder()
                .username(docName)
                .email(docName + "@test.vn")
                .password(passwordEncoder.encode("pass123"))
                .specialty("Nội tổng quát")
                .active(true)
                .build());
        userRepository.save(User.builder()
                .username(adminName)
                .email(adminName + "@antam.vn")
                .password(passwordEncoder.encode("admin123"))
                .role("ROLE_ADMIN")
                .active(true)
                .build());

        MockHttpSession userSession = loginUserSession(userName, "pass123");
        MockHttpSession docSession = loginDoctorSession(docName, "pass123");
        MockHttpSession adminSession = loginUserSession(adminName, "admin123");

        // ROLE_USER và ROLE_DOCTOR bị chặn 403
        mockMvc.perform(get("/api/admin/catalog/tree").session(userSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/catalog/departments")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Khoa Test\"}"))
                .andExpect(status().isForbidden());

        // ROLE_ADMIN thêm/sửa/xóa Khoa -> Bệnh -> Triệu chứng thành công
        MvcResult deptRes = mockMvc.perform(post("/api/admin/catalog/departments")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "TEST_DEPT",
                                  "name": "Khoa Thử Nghiệm",
                                  "description": "Mô tả thử nghiệm"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andReturn();
        long deptId = objectMapper.readTree(deptRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(put("/api/admin/catalog/departments/{id}", deptId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Khoa Thử Nghiệm Cập Nhật"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Khoa Thử Nghiệm Cập Nhật"));

        MvcResult disRes = mockMvc.perform(post("/api/admin/catalog/diseases")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "departmentId": %d,
                                  "name": "Bệnh Thử Nghiệm",
                                  "note": "ghi chú mẫu"
                                }
                                """.formatted(deptId)))
                .andExpect(status().isOk())
                .andReturn();
        long diseaseId = objectMapper.readTree(disRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(put("/api/admin/catalog/diseases/{id}", diseaseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Bệnh Thử Nghiệm Sửa"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Bệnh Thử Nghiệm Sửa"));

        MvcResult symRes = mockMvc.perform(post("/api/admin/catalog/symptoms")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "diseaseId": %d,
                                  "name": "triệu chứng thử",
                                  "emergency": true
                                }
                                """.formatted(diseaseId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.emergency").value(true))
                .andReturn();
        long symptomId = objectMapper.readTree(symRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(put("/api/admin/catalog/symptoms/{id}", symptomId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "triệu chứng đã sửa",
                                  "emergency": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("triệu chứng đã sửa"))
                .andExpect(jsonPath("$.data.emergency").value(false));

        mockMvc.perform(delete("/api/admin/catalog/symptoms/{id}", symptomId).session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/admin/catalog/diseases/{id}", diseaseId).session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/admin/catalog/departments/{id}", deptId).session(adminSession))
                .andExpect(status().isOk());
    }

    private MockHttpSession loginUserSession(String username, String password) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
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

    private MockHttpSession loginDoctorSession(String username, String password) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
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
}
