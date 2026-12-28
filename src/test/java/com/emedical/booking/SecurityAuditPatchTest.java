package com.emedical.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.AppointmentStatus;
import com.emedical.booking.entity.ChildProfile;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.ChildProfileRepository;
import com.emedical.booking.repository.ChildVaccinationRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.repository.PatientHealthMetricRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.OtpService;
import com.emedical.booking.util.ClinicTimeConstants;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAuditPatchTest {

    @Autowired
    private MockMvc mockMvc;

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

    private User createPatient(String username, String phone) {
        return userRepository.save(User.builder()
                .username(username)
                .full_name("Bệnh nhân " + username)
                .phone(phone)
                .password(passwordEncoder.encode("pass123"))
                .role("ROLE_USER")
                .active(true)
                .build());
    }

    private Doctor createDoctor(String username, String specialty) {
        return doctorRepository.save(Doctor.builder()
                .username(username)
                .email(username + "@antam.vn")
                .password(passwordEncoder.encode("docpass123"))
                .specialty(specialty)
                .room_number("P.201")
                .active(true)
                .build());
    }

    private MockHttpSession loginPatient(String username) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "pass123",
                                  "portal": "PATIENT"
                                }
                                """.formatted(username)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) res.getRequest().getSession(false);
    }

    private MockHttpSession loginDoctor(String username) throws Exception {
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
                .andExpect(status().isOk());

        Integer otp = otpService.getLoginOtp(OtpService.DOCTOR_SCOPE, username);
        MvcResult res = mockMvc.perform(post("/api/auth/verify-login-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "otp": %d,
                                  "portal": "DOCTOR"
                                }
                                """.formatted(username, otp)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) res.getRequest().getSession(false);
    }

    @Test
    void patientCannotSelfApproveOrCompleteAppointmentViaUpdateEndpoint() throws Exception {
        User patient = createPatient("sec_patient_1", "0901234561");
        Doctor doctor = createDoctor("sec_doc_1", "Nội tổng quát");
        LocalDate tomorrow = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE).plusDays(1);

        DoctorSlot rawSlot = new DoctorSlot();
        rawSlot.setDoctor(doctor);
        rawSlot.setDate(tomorrow);
        rawSlot.setWorkDate(tomorrow);
        rawSlot.setStartTime(LocalTime.of(9, 0));
        rawSlot.setEndTime(LocalTime.of(10, 0));
        rawSlot.setActive(true);
        rawSlot.setBook(true);
        DoctorSlot slot = doctorSlotRepository.save(rawSlot);

        Appoinment appt = appoinmentRepository.save(Appoinment.builder()
                .user(patient)
                .patient_id(patient.getUser_id())
                .patientName(patient.getFull_name())
                .phone(patient.getPhone())
                .doctor(doctor)
                .doctorUsername(doctor.getUsername())
                .doctorSlot(slot)
                .date(tomorrow)
                .startTime(LocalTime.of(9, 0))
                .status(AppointmentStatus.PENDING.name())
                .reason("Khám tổng quát")
                .build());

        MockHttpSession patientSession = loginPatient(patient.getUsername());

        for (String forbiddenStatus : new String[] { "CONFIRMED", "IN_PROGRESS", "COMPLETED" }) {
            mockMvc.perform(put("/api/appointment/update")
                            .session(patientSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "appoinmentId": %d,
                                      "status": "%s"
                                    }
                                    """.formatted(appt.getAppoinments_id(), forbiddenStatus)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false));
        }

        Appoinment reloaded = appoinmentRepository.findById(appt.getAppoinments_id()).orElseThrow();
        assertEquals(AppointmentStatus.PENDING.name(), reloaded.getStatus());
    }

    @Test
    void doctorCannotOverwriteMedicalRecordOwnershipOnUpdate() throws Exception {
        User patientA = createPatient("sec_pat_a", "0901234562");
        User patientB = createPatient("sec_pat_b", "0901234563");
        Doctor docA = createDoctor("sec_doc_a", "Nội tổng quát");
        Doctor docB = createDoctor("sec_doc_b", "Nội tổng quát");
        LocalDate today = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);

        Appoinment appt = appoinmentRepository.save(Appoinment.builder()
                .user(patientA)
                .patient_id(patientA.getUser_id())
                .patientName(patientA.getFull_name())
                .phone(patientA.getPhone())
                .doctor(docA)
                .doctorUsername(docA.getUsername())
                .date(today)
                .startTime(LocalTime.of(8, 30))
                .status(AppointmentStatus.CONFIRMED.name())
                .reason("Đau đầu")
                .build());

        Medical_records record = medicalRecordsRepository.save(Medical_records.builder()
                .appoinment(appt)
                .patient_id(patientA.getUser_id())
                .patientName(patientA.getFull_name())
                .doctor_id(docA.getDoctor_id())
                .doctorName(docA.getUsername())
                .diagnosis("Đau đầu căng cơ")
                .build());

        MockHttpSession docASession = loginDoctor(docA.getUsername());

        mockMvc.perform(put("/api/medical-records/update")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "patient_id": %d,
                                  "diagnosis": "Đổi bệnh nhân"
                                }
                                """.formatted(record.getMedical_id(), patientB.getUser_id())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(put("/api/medical-records/update")
                        .session(docASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "medical_recordId": %d,
                                  "doctorId": %d,
                                  "diagnosis": "Đổi bác sĩ"
                                }
                                """.formatted(record.getMedical_id(), docB.getDoctor_id())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));

        Medical_records reloaded = medicalRecordsRepository.findById(record.getMedical_id()).orElseThrow();
        assertEquals(patientA.getUser_id(), reloaded.getPatient_id());
        assertEquals(docA.getDoctor_id(), reloaded.getDoctor_id());
        assertEquals("Đau đầu căng cơ", reloaded.getDiagnosis());
    }

    @Test
    void malformedPrescriptionItemsJsonIsRejectedWith400InsteadOfSwallowing() throws Exception {
        User patient = createPatient("sec_pat_json", "0901234564");
        Doctor doc = createDoctor("sec_doc_json", "Nội tổng quát");
        LocalDate today = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);

        Appoinment appt = appoinmentRepository.save(Appoinment.builder()
                .user(patient)
                .patient_id(patient.getUser_id())
                .patientName(patient.getFull_name())
                .phone(patient.getPhone())
                .doctor(doc)
                .doctorUsername(doc.getUsername())
                .date(today)
                .startTime(LocalTime.of(10, 0))
                .status(AppointmentStatus.CONFIRMED.name())
                .reason("Sốt nhẹ")
                .build());

        MockHttpSession docSession = loginDoctor(doc.getUsername());

        mockMvc.perform(post("/api/medical-records/create")
                        .session(docSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "diagnosis": "Sốt siêu vi",
                                  "prescriptionItemsJson": "{not-valid-json"
                                }
                                """.formatted(appt.getAppoinments_id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void legacyVerifyOtpEndpointsAreClosedAndChildHistoryUsesDbQuery() throws Exception {
        MvcResult userVerifyRes = mockMvc.perform(post("/api/user/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "username": "anyone", "otp": 123456 }
                                """))
                .andReturn();
        assertNotEquals(200, userVerifyRes.getResponse().getStatus());

        MvcResult docVerifyRes = mockMvc.perform(post("/api/doctor/verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "username": "anyone", "otp": 123456 }
                                """))
                .andReturn();
        assertNotEquals(200, docVerifyRes.getResponse().getStatus());

        User parent = createPatient("sec_parent", "0901234565");
        Doctor pedDoc = createDoctor("sec_ped_doc", "Nhi");
        LocalDate today = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE);
        ChildProfile child = childProfileRepository.save(ChildProfile.builder()
                .parent(parent)
                .fullName("Bé An Tâm")
                .dateOfBirth(today.minusYears(4))
                .build());

        Appoinment childAppt = appoinmentRepository.save(Appoinment.builder()
                .user(parent)
                .patient_id(parent.getUser_id())
                .childProfile(child)
                .patientName(child.getFullName())
                .phone(parent.getPhone())
                .doctor(pedDoc)
                .doctorUsername(pedDoc.getUsername())
                .date(today)
                .startTime(LocalTime.of(14, 0))
                .status(AppointmentStatus.COMPLETED.name())
                .reason("Khám nhi")
                .build());

        medicalRecordsRepository.save(Medical_records.builder()
                .appoinment(childAppt)
                .patient_id(parent.getUser_id())
                .patientName(child.getFullName())
                .doctor_id(pedDoc.getDoctor_id())
                .doctorName(pedDoc.getUsername())
                .departmentName("Nhi")
                .diagnosis("Viêm họng cấp")
                .examDate(today)
                .build());

        MockHttpSession docSession = loginDoctor(pedDoc.getUsername());
        mockMvc.perform(get("/api/medical-records/patient-history")
                        .session(docSession)
                        .param("childProfileId", String.valueOf(child.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].diagnosis").value("Viêm họng cấp"));
    }
}
