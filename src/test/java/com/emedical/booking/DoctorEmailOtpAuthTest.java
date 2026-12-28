package com.emedical.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.emedical.booking.entity.Doctor;
import com.emedical.booking.repository.DoctorRepository;
import com.emedical.booking.service.OtpService;

@SpringBootTest
@AutoConfigureMockMvc
class DoctorEmailOtpAuthTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OtpService otpService;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void testDoctorRegisterAndResetPasswordWithEmailOtp() throws Exception {
        String email = "bs.otptest." + System.nanoTime() + "@gmail.com";

        // 1. Send register OTP
        mockMvc.perform(post("/api/auth/doctor/send-register-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // 2. Cooldown 60s blocks immediate resend
        mockMvc.perform(post("/api/auth/doctor/send-register-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isBadRequest());

        String registerOtp = otpService.getDoctorActionOtpForTest("register", email);
        assertNotNull(registerOtp);
        assertEquals(6, registerOtp.length());

        // 3. Register doctor with valid OTP (without specialty -> Admin assigns later)
        mockMvc.perform(post("/api/auth/doctor/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"
                                + "\"email\":\"" + email + "\","
                                + "\"fullName\":\"BS Test OTP\","
                                + "\"password\":\"DoctorPass@123\","
                                + "\"otp\":\"" + registerOtp + "\""
                                + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.email").value(email));

        Doctor saved = doctorRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertTrue(passwordEncoder.matches("DoctorPass@123", saved.getPassword()));

        // 4. Send reset OTP
        mockMvc.perform(post("/api/auth/doctor/send-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        String resetOtp = otpService.getDoctorActionOtpForTest("reset", email);
        assertNotNull(resetOtp);

        // 5. Reset password with valid OTP
        mockMvc.perform(post("/api/auth/doctor/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"
                                + "\"email\":\"" + email + "\","
                                + "\"otp\":\"" + resetOtp + "\","
                                + "\"newPassword\":\"NewPass@456\""
                                + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        Doctor updated = doctorRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertTrue(passwordEncoder.matches("NewPass@456", updated.getPassword()));
    }
}
