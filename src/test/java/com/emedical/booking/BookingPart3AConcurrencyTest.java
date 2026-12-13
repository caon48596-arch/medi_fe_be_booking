package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.AppointmentStatus;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.service.AppoinmentService;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class BookingPart3AConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private AppoinmentRepository appoinmentRepository;

    @Autowired
    private AppoinmentService appoinmentService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private Doctor createDoctor(String prefix, String specialty) {
        String suffix = String.valueOf(System.nanoTime());
        return doctorRepository.save(Doctor.builder()
                .username(prefix + "_" + suffix)
                .email(prefix + "_" + suffix + "@antam.vn")
                .password(passwordEncoder.encode("pass123"))
                .specialty(specialty)
                .room_number("P.101")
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
    void publicBook_SavesPatientAgeSymptomsDoctorAndSlot_AndRejectsDoctorMismatch() throws Exception {
        Doctor doctorA = createDoctor("doc_a", "Nhi");
        Doctor doctorB = createDoctor("doc_b", "Nội tổng quát");
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        DoctorSlot slotA = createSlot(doctorA, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));

        // Mismatched doctorId vs slotId -> 400
        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé An",
                                  "patientAge": 6,
                                  "phone": "0911223344",
                                  "specialty": "Nhi",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt", "ho"]
                                }
                                """.formatted(doctorB.getDoctor_id(), slotA.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(containsString("không thuộc bác sĩ")));

        // Valid booking with patientAge, symptoms, doctorId, slotId
        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé An",
                                  "patientAge": 6,
                                  "phone": "0911223344",
                                  "specialty": "Nhi",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt", "ho"]
                                }
                                """.formatted(doctorA.getDoctor_id(), slotA.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.patientAge").value(6))
                .andExpect(jsonPath("$.data.doctorUsername").value(doctorA.getUsername()))
                .andExpect(jsonPath("$.data.reason").value("sốt, ho"));
    }

    @Test
    void concurrentBookingSameSlot_OnlyOneSucceeds_OthersFail() throws Exception {
        Doctor doctor = createDoctor("doc_conc", "Nội tổng quát");
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(2);
        DoctorSlot slot = createSlot(doctor, tomorrow, LocalTime.of(14, 0), LocalTime.of(15, 0));
        Long slotId = slot.getDoctorSlot_Id();

        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Appoinment> successes = Collections.synchronizedList(new ArrayList<>());
        List<String> failures = Collections.synchronizedList(new ArrayList<>());

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    BookingRequest req = new BookingRequest();
                    req.setPatientName("Bệnh nhân " + idx);
                    req.setPatientAge(25 + idx);
                    req.setPhone("098800000" + idx);
                    req.setSpecialty("Nội tổng quát");
                    req.setDoctorId(doctor.getDoctor_id());
                    req.setSlotId(slotId);
                    req.setSymptoms(List.of("đau đầu"));
                    Appoinment booked = appoinmentService.bookGuestAppointment(req);
                    successes.add(booked);
                } catch (Exception ex) {
                    failures.add(ex.getMessage());
                }
            }));
        }

        readyLatch.await();
        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        executor.shutdown();

        assertEquals(1, successes.size(), "Chỉ duy nhất 1 người được đặt thành công cùng 1 slot");
        assertEquals(3, failures.size(), "3 người còn lại phải bị từ chối");
        for (String msg : failures) {
            assertTrue(msg != null && msg.contains("đã được người khác đặt"),
                    "Thông báo lỗi thực tế: " + msg);
        }
        assertEquals(1, appoinmentRepository.findByDoctorSlotId(slotId).size());
    }

    @Test
    void bookingAndReschedule_EnforceAgeSpecialty_PastTimeVN_InfantMonths_AndLegacyCompatibility() throws Exception {
        Doctor pedDoc = createDoctor("doc_ped_rule", "Nhi");
        Doctor intDoc = createDoctor("doc_int_rule", "Nội tổng quát");

        LocalDate todayVn = LocalDate.now(AppoinmentService.CLINIC_ZONE);
        LocalTime nowVn = LocalTime.now(AppoinmentService.CLINIC_ZONE);
        LocalDate tomorrow = todayVn.plusDays(1);
        LocalDate yesterday = todayVn.minusDays(1);

        DoctorSlot pedTomorrowSlot = createSlot(pedDoc, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));
        DoctorSlot pedTomorrowSlot2 = createSlot(pedDoc, tomorrow, LocalTime.of(10, 0), LocalTime.of(11, 0));
        DoctorSlot intTomorrowSlot = createSlot(intDoc, tomorrow, LocalTime.of(9, 0), LocalTime.of(10, 0));
        DoctorSlot intTomorrowSlot2 = createSlot(intDoc, tomorrow, LocalTime.of(11, 0), LocalTime.of(12, 0));
        DoctorSlot pedYesterdaySlot = createSlot(pedDoc, yesterday, LocalTime.of(9, 0), LocalTime.of(10, 0));

        // 1. Chặn đặt lệch khoa theo tuổi: dưới 16 không đặt Nội; >= 16 không đặt Nhi
        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé 10 tuổi",
                                  "patientAge": 10,
                                  "phone": "0912000111",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(intDoc.getDoctor_id(), intTomorrowSlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("dưới 16 tuổi")));

        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Người lớn 25 tuổi",
                                  "patientAge": 25,
                                  "phone": "0912000222",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedTomorrowSlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("từ 16 tuổi trở lên")));

        // 2. Chặn đặt slot quá khứ (ngày hôm qua và giờ đã qua hôm nay theo giờ Việt Nam)
        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé Hôm Qua",
                                  "patientAge": 7,
                                  "phone": "0912000333",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "date": "%s",
                                  "symptoms": ["ho"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedYesterdaySlot.getDoctorSlot_Id(), tomorrow)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("quá khứ")));

        if (nowVn.isAfter(LocalTime.of(0, 5))) {
            LocalTime pastStart = nowVn.minusMinutes(2).withSecond(0).withNano(0);
            DoctorSlot todayPastSlot = createSlot(pedDoc, todayVn, pastStart, pastStart.plusMinutes(30));
            mockMvc.perform(post("/api/appointment/public/book")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "patientName": "Bé Đã Qua Giờ",
                                      "patientAge": 7,
                                      "phone": "0912000444",
                                      "doctorId": %d,
                                      "slotId": %d,
                                      "symptoms": ["ho"]
                                    }
                                    """.formatted(pedDoc.getDoctor_id(), todayPastSlot.getDoctorSlot_Id())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(containsString("đã qua")));
        }

        // 3. Trẻ dưới 1 tuổi nhập số tháng tuổi (0 tuổi, 8 tháng) -> gợi ý Nhi & đặt Nhi OK, đặt Nội bị chặn
        mockMvc.perform(post("/api/catalog/suggest-department")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"age\":0,\"ageMonths\":8,\"symptoms\":[\"ho\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestedDepartment").value("Nhi"))
                .andExpect(jsonPath("$.data.ageMonths").value(8));

        mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé Sơ Sinh",
                                  "patientAge": 0,
                                  "patientAgeMonths": 8,
                                  "phone": "0912000555",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(intDoc.getDoctor_id(), intTomorrowSlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest());

        String infantBookJson = mockMvc.perform(post("/api/appointment/public/book")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "patientName": "Bé Sơ Sinh",
                                  "patientAge": 0,
                                  "patientAgeMonths": 8,
                                  "phone": "0912000555",
                                  "doctorId": %d,
                                  "slotId": %d,
                                  "symptoms": ["sốt"]
                                }
                                """.formatted(pedDoc.getDoctor_id(), pedTomorrowSlot.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientAge").value(0))
                .andExpect(jsonPath("$.data.patientAgeMonths").value(8))
                .andReturn().getResponse().getContentAsString();
        long infantAppId = objectMapper.readTree(infantBookJson).path("data").path("appoinments_id").asLong();

        // 4. Đổi lịch cũng phải theo các quy tắc trên, lịch hẹn cũ không có tuổi vẫn mở/đổi được
        // Bé sơ sinh không thể đổi sang slot Nội tổng quát
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0912000555",
                                  "newSlotId": %d
                                }
                                """.formatted(infantAppId, intTomorrowSlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("dưới 16 tuổi")));

        // Bé sơ sinh không thể đổi sang slot quá khứ
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0912000555",
                                  "newSlotId": %d
                                }
                                """.formatted(infantAppId, pedYesterdaySlot.getDoctorSlot_Id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("quá khứ")));

        // Bé sơ sinh đổi sang slot Nhi hợp lệ -> OK
        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0912000555",
                                  "newSlotId": %d
                                }
                                """.formatted(infantAppId, pedTomorrowSlot2.getDoctorSlot_Id())))
                .andExpect(status().isOk());

        // Lịch hẹn cũ không có tuổi (patientAge = null, patientAgeMonths = null) vẫn tra cứu & đổi lịch được
        intTomorrowSlot.setBook(true);
        doctorSlotRepository.save(intTomorrowSlot);
        Appoinment legacyApp = appoinmentRepository.save(Appoinment.builder()
                .doctor(intDoc)
                .doctor_id(intDoc.getDoctor_id())
                .doctorSlot(intTomorrowSlot)
                .doctorSlot_id(intTomorrowSlot.getDoctorSlot_Id())
                .doctorUsername(intDoc.getUsername())
                .patientName("Bệnh Nhân Cũ")
                .phone("0912999888")
                .date(tomorrow)
                .startTime(LocalTime.of(9, 0))
                .reason("Khám cũ")
                .status(AppointmentStatus.PENDING.name())
                .active(true)
                .build());

        mockMvc.perform(get("/api/appointment/public/lookup")
                        .param("appointmentId", String.valueOf(legacyApp.getAppoinments_id()))
                        .param("phone", "0912999888"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientName").value("Bệnh Nhân Cũ"));

        mockMvc.perform(post("/api/appointment/public/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "appointmentId": %d,
                                  "phone": "0912999888",
                                  "newSlotId": %d
                                }
                                """.formatted(legacyApp.getAppoinments_id(), intTomorrowSlot2.getDoctorSlot_Id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.doctorSlot_id").value(intTomorrowSlot2.getDoctorSlot_Id()));
    }
}