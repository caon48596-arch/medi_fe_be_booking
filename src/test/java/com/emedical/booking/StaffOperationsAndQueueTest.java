package com.emedical.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.AppointmentStatus;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.Medical_records;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.Medical_recordsRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.StaffOperationsService;
import com.emedical.booking.util.ClinicTimeConstants;

@SpringBootTest
@AutoConfigureMockMvc
class StaffOperationsAndQueueTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private AppoinmentRepository appoinmentRepository;

    @Autowired
    private Medical_recordsRepository medicalRecordsRepository;

    @Autowired
    private AppoinmentService appoinmentService;

    @Autowired
    private StaffOperationsService staffOperationsService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Doctor createTestDoctor(String suffix) {
        return doctorRepository.save(Doctor.builder()
                .username("doc_q_" + suffix)
                .email("doc_q_" + suffix + "@gmail.com")
                .password(passwordEncoder.encode("AnTam@2026"))
                .specialty("Nội tổng quát")
                .room_number("P999")
                .active(true)
                .build());
    }

    @Test
    void testNoShowRequeueAfter10WithFullQueue() {
        String suffix = String.valueOf(System.nanoTime());
        Doctor doc = createTestDoctor(suffix);
        LocalDate day = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE).plusDays(2);

        List<Appoinment> created = new ArrayList<>();
        for (int i = 1; i <= 14; i++) {
            created.add(appoinmentRepository.save(Appoinment.builder()
                    .doctor(doc)
                    .doctorUsername(doc.getUsername())
                    .patientName("BN " + i)
                    .phone("09000000" + String.format("%02d", i))
                    .date(day)
                    .startTime(LocalTime.of(8, 0).plusMinutes(i * 15L))
                    .status(i == 1 ? AppointmentStatus.IN_PROGRESS.name() : AppointmentStatus.CONFIRMED.name())
                    .queueOrder(i)
                    .active(true)
                    .build()));
        }

        // Mark patient #2 as no-show
        Appoinment absent = appoinmentService.markNoShowPendingCall(doc.getDoctor_id(), created.get(1).getAppoinments_id());
        assertEquals(AppointmentStatus.NO_SHOW_PENDING_CALL.name(), absent.getStatus());

        // Requeue after 10 slots -> placed at index 10 (queueOrder = 11)
        Appoinment requeued = appoinmentService.requeueNoShowAfter10(absent.getAppoinments_id(), "Đã gọi lại thành công");
        assertEquals(AppointmentStatus.CONFIRMED.name(), requeued.getStatus());
        assertEquals(11, requeued.getQueueOrder());
    }

    @Test
    void testNoShowRequeueShortQueueAndCancelReleasesSlot() {
        String suffix = String.valueOf(System.nanoTime());
        Doctor doc = createTestDoctor("s" + suffix);
        LocalDate day = LocalDate.now(ClinicTimeConstants.CLINIC_ZONE).plusDays(3);

        DoctorSlot slot = new DoctorSlot();
        slot.setDoctor(doc);
        slot.setUsername(doc.getUsername());
        slot.setDate(day);
        slot.setWorkDate(day);
        slot.setStartTime(LocalTime.of(9, 0));
        slot.setEndTime(LocalTime.of(9, 30));
        slot.setSize(1);
        slot.setActive(true);
        slot.setBook(true);
        slot = doctorSlotRepository.save(slot);

        Appoinment a1 = appoinmentRepository.save(Appoinment.builder()
                .doctor(doc).doctorUsername(doc.getUsername()).patientName("A1").phone("0911111111")
                .date(day).startTime(LocalTime.of(8, 30)).status(AppointmentStatus.IN_PROGRESS.name())
                .queueOrder(1).active(true).build());
        Appoinment a2 = appoinmentRepository.save(Appoinment.builder()
                .doctor(doc).doctorUsername(doc.getUsername()).doctorSlot(slot).patientName("A2").phone("0922222222")
                .date(day).startTime(LocalTime.of(9, 0)).status(AppointmentStatus.CONFIRMED.name())
                .queueOrder(2).active(true).build());
        appoinmentRepository.save(Appoinment.builder()
                .doctor(doc).doctorUsername(doc.getUsername()).patientName("A3").phone("0933333333")
                .date(day).startTime(LocalTime.of(9, 30)).status(AppointmentStatus.CONFIRMED.name())
                .queueOrder(3).active(true).build());

        assertNotNull(a1.getAppoinments_id());
        appoinmentService.markNoShowPendingCall(doc.getDoctor_id(), a2.getAppoinments_id());
        // Less than 10 waiting -> goes to end (#3)
        Appoinment pushed = appoinmentService.requeueNoShowAfter10(a2.getAppoinments_id(), null);
        assertEquals(3, pushed.getQueueOrder());

        // Mark no-show again and cancel -> releases slot
        appoinmentService.markNoShowPendingCall(doc.getDoctor_id(), a2.getAppoinments_id());
        Appoinment cancelled = appoinmentService.cancelNoShow(a2.getAppoinments_id(), "Không nghe máy");
        assertEquals(AppointmentStatus.NO_SHOW_CANCELLED.name(), cancelled.getStatus());
        DoctorSlot reloadedSlot = doctorSlotRepository.findById(slot.getDoctorSlot_Id()).orElseThrow();
        assertFalse(reloadedSlot.isBook());
    }

    @Test
    @WithMockUser(username = "staff_quay", roles = {"STAFF"})
    void testStaffEndpointsAndAdminForbidden() throws Exception {
        // Public online consultation
        String body = "{\"phone\":\"0988776655\",\"symptomNote\":\"Ho khan 3 ngày\"}";
        mockMvc.perform(post("/api/consultations/public")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Staff can read consultations
        mockMvc.perform(get("/api/staff/consultations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Staff can dispense prescription & manage inventory
        Medical_records rx = medicalRecordsRepository.save(Medical_records.builder()
                .patientName("BN RX")
                .doctorName("bs_minh")
                .diagnosis("Cảm cúm")
                .prescription("Paracetamol 500mg x 10 viên")
                .pharmacyStatus("PENDING_DISPENSE")
                .build());
        mockMvc.perform(post("/api/staff/prescriptions/" + rx.getMedical_id() + "/dispense"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pharmacyStatus").value("DISPENSED"));

        var med = staffOperationsService.createMedicine(com.emedical.booking.entity.MedicineInventory.builder()
                .name("Test Med " + System.nanoTime())
                .unit("Hộp")
                .stockQuantity(12)
                .lowStockThreshold(15)
                .build());
        mockMvc.perform(put("/api/staff/inventory/" + med.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stockQuantity\":40}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQuantity").value(40));

        // Staff CANNOT access /api/admin/**
        mockMvc.perform(get("/api/admin/staff"))
                .andExpect(status().isForbidden());
        assertTrue(staffOperationsService.getAllInventory().size() >= 1);
    }
}
