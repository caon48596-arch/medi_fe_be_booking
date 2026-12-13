package com.emedical.booking;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.service.AppoinmentService;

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
}