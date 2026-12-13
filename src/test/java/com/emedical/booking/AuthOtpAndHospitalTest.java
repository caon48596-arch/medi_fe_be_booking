package com.emedical.booking;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.emedical.booking.dto.DoctorDTO.RegisterDoctorRequest;
import com.emedical.booking.dto.DoctorSlotDTO.GenerateSlotsDTO;
import com.emedical.booking.dto.UserDTO.BookingRequest;
import com.emedical.booking.dto.UserDTO.LoginRequest;
import com.emedical.booking.dto.UserDTO.OtpData;
import com.emedical.booking.dto.UserDTO.RegisterRequest;
import com.emedical.booking.entity.Appoinment;
import com.emedical.booking.entity.Doctor;
import com.emedical.booking.entity.DoctorSlot;
import com.emedical.booking.entity.User;
import com.emedical.booking.repository.AppoinmentRepository;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.repository.DoctorSlotRepository;
import com.emedical.booking.repository.UserRepository;
import com.emedical.booking.service.AppoinmentService;
import com.emedical.booking.service.DoctorService;
import com.emedical.booking.service.DoctorSlotsService;
import com.emedical.booking.service.UserService;

@SpringBootTest
public class AuthOtpAndHospitalTest {

    @Autowired
    private UserService userService;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private AppoinmentRepository appoinmentRepository;

    @Autowired
    private DoctorSlotRepository doctorSlotRepository;

    @Autowired
    private DoctorSlotsService doctorSlotsService;

    @Autowired
    private AppoinmentService appoinmentService;

    @BeforeEach
    void setUp() {
        appoinmentRepository.deleteAll();
        doctorSlotRepository.deleteAll();
        userRepository.deleteAll();
        doctorRepository.deleteAll();
    }

    @Test
    void testPatientRegisterWithoutOtpAndLoginWithOtp() {
        // 1. Đăng ký bệnh nhân thành công trực tiếp, không bắt OTP
        RegisterRequest registerRequest = new RegisterRequest();
        registerRequest.setUsername("patient_nguyen");
        registerRequest.setPassword("password123");
        registerRequest.setConfirmPassword("password123");
        registerRequest.setEmail("patient_nguyen@test.com");
        registerRequest.setFullName("Nguyễn Văn Bệnh Nhân");
        registerRequest.setPhone("0987654321");

        User registeredUser = userService.register(registerRequest);
        assertNotNull(registeredUser.getUser_id(), "User ID phải được tạo trong CSDL");
        assertTrue(registeredUser.isActive(), "Tài khoản người dùng phải active");
        assertEquals("patient_nguyen", registeredUser.getUsername());

        // 2. Đăng nhập Bước 1: Nhập đúng username + password -> Tạo mã OTP xác nhận đăng nhập
        LoginRequest loginStep1 = new LoginRequest();
        loginStep1.setUsername("patient_nguyen");
        loginStep1.setPassword("password123");

        User userAfterStep1 = userService.validateCredentialsAndCreateOtp(loginStep1);
        assertEquals("patient_nguyen", userAfterStep1.getUsername());

        Integer otp = userService.getLoginOtp("patient_nguyen");
        assertNotNull(otp, "Hệ thống phải sinh mã OTP đăng nhập");
        assertTrue(otp >= 100000 && otp <= 999999, "Mã OTP phải có 6 chữ số");

        // 3. Đăng nhập Bước 2: Thử nhập sai OTP >= MAX_ATTEMPTS lần -> Bị khóa/xóa OTP
        int wrongOtp = 999999 == otp ? 111111 : 999999;
        for (int i = 0; i < OtpData.MAX_ATTEMPTS; i++) {
            assertThrows(RuntimeException.class, () -> {
                userService.verifyLoginOtp("patient_nguyen", wrongOtp);
            }, "Nhập sai OTP phải ném ra lỗi");
        }
        assertNull(userService.getLoginOtp("patient_nguyen"), "OTP phải bị xóa sau khi nhập sai quá số lần");
        assertThrows(RuntimeException.class, () -> {
            userService.verifyLoginOtp("patient_nguyen", otp);
        }, "OTP đã bị khóa không thể dùng lại kể cả nhập đúng");

        // Cấp lại OTP mới và đăng nhập thành công
        userService.validateCredentialsAndCreateOtp(loginStep1);
        Integer freshOtp = userService.getLoginOtp("patient_nguyen");
        assertNotNull(freshOtp);
        User loggedInUser = userService.verifyLoginOtp("patient_nguyen", freshOtp);
        assertNotNull(loggedInUser);
        assertEquals("patient_nguyen", loggedInUser.getUsername());

        // 5. Đăng nhập bằng Email cũng sinh và xác thực OTP ổn định
        LoginRequest emailLogin = new LoginRequest();
        emailLogin.setUsername("patient_nguyen@test.com");
        emailLogin.setPassword("password123");
        User userByEmail = userService.validateCredentialsAndCreateOtp(emailLogin);
        assertEquals("patient_nguyen", userByEmail.getUsername());
        Integer emailOtp = userService.getLoginOtp("patient_nguyen@test.com");
        assertNotNull(emailOtp);
        User verifiedByEmail = userService.verifyLoginOtp("patient_nguyen@test.com", emailOtp);
        assertEquals("patient_nguyen", verifiedByEmail.getUsername());
    }

    @Test
    void testDoctorRegisterInternalHospitalAndLoginWithOtp() {
        // 1. Đăng ký bác sĩ nội bộ của 1 bệnh viện duy nhất với chuyên khoa nội bộ
        RegisterDoctorRequest docRequest = new RegisterDoctorRequest();
        docRequest.setUsername("bacsi_timmach");
        docRequest.setPassword("doctorPass123");
        docRequest.setConfirmPassword("doctorPass123");
        docRequest.setEmail("bs_timmach@hospital.vn");
        docRequest.setSpecialty("Nội tổng quát");
        docRequest.setRoom_number("Phòng 205 - Khu B");
        docRequest.setPrice(300000);

        Doctor registeredDoc = doctorService.register(docRequest);
        assertNotNull(registeredDoc.getDoctor_id());
        assertTrue(registeredDoc.isActive());
        assertEquals("Nội tổng quát", registeredDoc.getSpecialty());
        assertEquals("Phòng 205 - Khu B", registeredDoc.getRoom_number());

        // 2. Bác sĩ đăng nhập Bước 1: Kiểm tra mật khẩu & sinh mã OTP
        LoginRequest docLoginStep1 = new LoginRequest();
        docLoginStep1.setUsername("bacsi_timmach");
        docLoginStep1.setPassword("doctorPass123");

        Doctor docAfterStep1 = doctorService.validateCredentialsAndCreateOtp(docLoginStep1);
        assertEquals("bacsi_timmach", docAfterStep1.getUsername());

        Integer docOtp = doctorService.getLoginOtp("bacsi_timmach");
        assertNotNull(docOtp, "Phải sinh mã OTP đăng nhập cho bác sĩ");

        // 3. Bác sĩ đăng nhập Bước 2: Nhập đúng mã OTP -> Thành công
        Doctor loggedInDoc = doctorService.verifyLoginOtp("bacsi_timmach", docOtp);
        assertNotNull(loggedInDoc);
        assertEquals("bacsi_timmach", loggedInDoc.getUsername());

        // 4. Bác sĩ đăng nhập bằng Email và cấp lại OTP liên tục không bị giới hạn
        LoginRequest docEmailLogin = new LoginRequest();
        docEmailLogin.setUsername("bs_timmach@hospital.vn");
        docEmailLogin.setPassword("doctorPass123");
        doctorService.validateCredentialsAndCreateOtp(docEmailLogin);
        doctorService.validateCredentialsAndCreateOtp(docEmailLogin);
        Integer latestDocOtp = doctorService.getLoginOtp("bs_timmach@hospital.vn");
        assertNotNull(latestDocOtp);
        Doctor docVerifiedByEmail = doctorService.verifyLoginOtp("bs_timmach@hospital.vn", latestDocOtp);
        assertEquals("bacsi_timmach", docVerifiedByEmail.getUsername());
    }

    @Test
    void testSingleHospitalAppointmentBooking() {
        // Tạo bác sĩ nội bộ
        RegisterDoctorRequest docRequest = new RegisterDoctorRequest();
        docRequest.setUsername("bacsi_nhi");
        docRequest.setPassword("pass123");
        docRequest.setConfirmPassword("pass123");
        docRequest.setEmail("bs_nhi@hospital.vn");
        docRequest.setSpecialty("Nhi");
        Doctor doc = doctorService.register(docRequest);

        // Tạo bệnh nhân
        RegisterRequest userReq = new RegisterRequest();
        userReq.setUsername("me_be_bong");
        userReq.setPassword("pass123");
        userReq.setConfirmPassword("pass123");
        userReq.setEmail("me_bong@example.com");
        userReq.setPhone("0981112223");
        userReq.setFullName("Lê Thị Bông");
        User user = userService.register(userReq);

        // Tạo slot khám cho bác sĩ vào ngày mai
        LocalDate tomorrow = LocalDate.now(AppoinmentService.CLINIC_ZONE).plusDays(1);
        GenerateSlotsDTO slotDto = new GenerateSlotsDTO();
        slotDto.setDoctorId(doc.getDoctor_id());
        slotDto.setWorkdate(tomorrow);
        slotDto.setStartShift(LocalTime.of(9, 0));
        slotDto.setEndShift(LocalTime.of(10, 0));
        doctorSlotsService.createDoctorSlots(slotDto);

        // Đặt lịch khám nội bộ tại Phòng khám Đa khoa An Tâm
        BookingRequest bookingReq = new BookingRequest();
        bookingReq.setUsername("me_be_bong");
        bookingReq.setDoctorId(doc.getDoctor_id());
        bookingReq.setSpecialty("Nhi");
        bookingReq.setDate(tomorrow);
        bookingReq.setStartTime("09:00:00");
        bookingReq.setReason("Bé bị sốt nhẹ và cần tiêm mũi nhắc lại");

        Appoinment appointment = userService.booking(bookingReq);
        assertNotNull(appointment.getAppoinments_id());
        assertEquals("PENDING", appointment.getStatus());
        assertEquals("bacsi_nhi", appointment.getDoctor().getUsername());
        assertEquals("me_be_bong", appointment.getUser().getUsername());
    }

    @Test
    void testHourlyDefaultSlotsAndSlotLifecycleAfterCompletion() {
        RegisterDoctorRequest docRequest = new RegisterDoctorRequest();
        docRequest.setUsername("bacsi_hourly");
        docRequest.setPassword("pass123");
        docRequest.setConfirmPassword("pass123");
        docRequest.setEmail("bs_hourly@hospital.vn");
        docRequest.setSpecialty("Nội tổng quát");
        Doctor doc = doctorService.register(docRequest);

        RegisterRequest userReq = new RegisterRequest();
        userReq.setUsername("patient_hourly");
        userReq.setPassword("pass123");
        userReq.setConfirmPassword("pass123");
        userReq.setEmail("patient_hourly@example.com");
        userReq.setPhone("0981112224");
        userReq.setFullName("Trần Thị Giờ");
        userService.register(userReq);

        // Không truyền durationMinutes -> mặc định tạo slot cách 1 tiếng (60 phút), không trùng lặp
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        GenerateSlotsDTO dto = new GenerateSlotsDTO();
        dto.setDoctorId(doc.getDoctor_id());
        dto.setWorkdate(tomorrow);
        dto.setStartShift(LocalTime.of(8, 0));
        dto.setEndShift(LocalTime.of(10, 0));

        List<DoctorSlot> created = doctorSlotsService.createDoctorSlots(dto);
        assertEquals(2, created.size());
        assertEquals(LocalTime.of(8, 0), created.get(0).getStartTime());
        assertEquals(LocalTime.of(9, 0), created.get(0).getEndTime());

        // Gọi tạo lại cùng ca -> không nhân đôi slot
        List<DoctorSlot> duplicateCall = doctorSlotsService.createDoctorSlots(dto);
        assertEquals(0, duplicateCall.size());

        // Bệnh nhân đặt theo chuyên khoa, ngày, giờ (không chọn bác sĩ) -> PENDING
        BookingRequest bookingReq = new BookingRequest();
        bookingReq.setUsername("patient_hourly");
        bookingReq.setSpecialty("Nội tổng quát");
        bookingReq.setDate(tomorrow);
        bookingReq.setStartTime("08:00");
        bookingReq.setReason("Khám tổng quát");

        Appoinment firstApp = userService.booking(bookingReq);
        assertEquals("PENDING", firstApp.getStatus());
        assertNotNull(firstApp.getDoctorSlot());
        assertTrue(doctorSlotRepository.findByDoctorSlot_Id(firstApp.getDoctorSlot().getDoctorSlot_Id()).orElseThrow().isBook());

        // Bác sĩ bấm xác nhận -> CONFIRMED
        Appoinment confirmed = appoinmentService.confirmAppointment(doc.getDoctor_id(), firstApp.getAppoinments_id());
        assertEquals("CONFIRMED", confirmed.getStatus());

        // Bác sĩ khám xong -> COMPLETED và slot mở lại (book = false)
        Appoinment completed = appoinmentService.completeAppointment(doc.getDoctor_id(), firstApp.getAppoinments_id());
        assertEquals("COMPLETED", completed.getStatus());
        assertFalse(doctorSlotRepository.findByDoctorSlot_Id(firstApp.getDoctorSlot().getDoctorSlot_Id()).orElseThrow().isBook());

        // Bệnh nhân đặt lại slot vừa mở -> thành công với trạng thái PENDING
        Appoinment secondApp = userService.booking(bookingReq);
        assertEquals("PENDING", secondApp.getStatus());
        assertNotEquals(firstApp.getAppoinments_id(), secondApp.getAppoinments_id());

        // Kiểm tra State Machine: không cho phép hoàn thành lịch PENDING, hủy lịch COMPLETED, hay xác nhận lịch CANCELLED
        assertThrows(RuntimeException.class, () ->
                appoinmentService.completeAppointment(doc.getDoctor_id(), secondApp.getAppoinments_id()));
        assertThrows(RuntimeException.class, () ->
                appoinmentService.cancelAppointment(firstApp.getAppoinments_id()));

        appoinmentService.cancelAppointment(secondApp.getAppoinments_id());
        assertThrows(RuntimeException.class, () ->
                appoinmentService.confirmAppointment(doc.getDoctor_id(), secondApp.getAppoinments_id()));

        // Kiểm tra Validate ngày giờ: chặn tạo slot quá khứ hoặc startShift >= endShift
        GenerateSlotsDTO pastSlotDto = new GenerateSlotsDTO();
        pastSlotDto.setDoctorId(doc.getDoctor_id());
        pastSlotDto.setWorkdate(LocalDate.now(AppoinmentService.CLINIC_ZONE).minusDays(1));
        pastSlotDto.setStartShift(LocalTime.of(8, 0));
        pastSlotDto.setEndShift(LocalTime.of(9, 0));
        assertThrows(RuntimeException.class, () -> doctorSlotsService.createDoctorSlots(pastSlotDto));

        GenerateSlotsDTO invalidShiftDto = new GenerateSlotsDTO();
        invalidShiftDto.setDoctorId(doc.getDoctor_id());
        invalidShiftDto.setWorkdate(tomorrow);
        invalidShiftDto.setStartShift(LocalTime.of(10, 0));
        invalidShiftDto.setEndShift(LocalTime.of(9, 0));
        assertThrows(RuntimeException.class, () -> doctorSlotsService.createDoctorSlots(invalidShiftDto));
    }
}
