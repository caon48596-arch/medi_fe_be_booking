package com.emedical.booking.security;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${CORS_ALLOWED_ORIGINS:*}")
    private String corsAllowedOrigins;

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration authenticationConfiguration)
            throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                // Cấu hình CORS cho Frontend React
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                
                // Tắt CSRF để React frontend gọi REST API thông suốt
                .csrf(csrf -> csrf.disable())

                // 1. Phân quyền truy cập API (Hỗ trợ cả đường dẫn trực tiếp /* và qua Reverse Proxy /api/*)
                .authorizeHttpRequests(auth -> auth
                        // Cho phép truy cập tĩnh, auth/OTP và API xem bác sĩ/slot công khai
                        .requestMatchers(
                                "/",
                                "/index.html",
                                "/manifest.webmanifest",
                                "/favicon.ico",
                                "/icons/**",
                                "/images/**",
                                "/error",
                                "/health",
                                "/api/health",
                                "/assets/**",
                                "/static/**",
                                "/auth/**",
                                "/api/auth/**",
                                "/user/register", "/api/user/register",
                                "/user/verify-login-otp", "/api/user/verify-login-otp",
                                "/user/login", "/api/user/login",
                                "/user/logout", "/api/user/logout",
                                "/doctor/verify-login-otp", "/api/doctor/verify-login-otp",
                                "/doctor/login", "/api/doctor/login",
                                "/doctor/logout", "/api/doctor/logout",
                                "/doctor/logout/*", "/api/doctor/logout/*",
                                "/doctor/list", "/api/doctor/list",
                                "/doctor/all", "/api/doctor/all",
                                "/doctor/*/slots", "/api/doctor/*/slots",
                                "/doctor-slots/read", "/api/doctor-slots/read",
                                "/doctor-slots/available", "/api/doctor-slots/available",
                                "/catalog/**", "/api/catalog/**",
                                "/consultations/public", "/api/consultations/public",
                                "/appointment/public/**", "/api/appointment/public/**")
                        .permitAll()

                        .requestMatchers("/admin/**", "/api/admin/**", "/doctor/register", "/api/doctor/register").hasRole("ADMIN")
                        .requestMatchers("/staff/**", "/api/staff/**").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers("/user/all", "/api/user/all", "/user/deleteUser/**", "/api/user/deleteUser/**").hasRole("ADMIN")
                        .requestMatchers("/children/**", "/api/children/**").hasAnyRole("USER", "DOCTOR", "ADMIN")
                        .requestMatchers("/health-metrics/**", "/api/health-metrics/**").hasAnyRole("USER", "DOCTOR", "ADMIN")
                        .requestMatchers("/doctor-slots/**", "/api/doctor-slots/**").hasAnyRole("DOCTOR", "ADMIN")
                        .requestMatchers("/doctor/**", "/api/doctor/**").hasAnyRole("DOCTOR", "ADMIN")
                        .requestMatchers("/user/**", "/api/user/**").hasAnyRole("USER", "DOCTOR", "ADMIN")
                        .requestMatchers("/appointment/**", "/api/appointment/**").authenticated()
                        .requestMatchers("/medical-records/**", "/api/medical-records/**").authenticated()

                        .anyRequest().authenticated())

                // 2. Sử dụng session phía server & tắt RequestCache để tránh tạo rác Redis Session trên EC2
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(fixation -> fixation.changeSessionId()))

                // 3. Trả về JSON chuẩn ResponseDTO cho lỗi 401 / 403 thay vì trang lỗi rỗng
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write(
                                    "{\"success\":false,\"message\":\"Vui lòng đăng nhập để tiếp tục\",\"data\":null}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.getWriter().write(
                                    "{\"success\":false,\"message\":\"Bạn không có quyền truy cập tài nguyên này\",\"data\":null}");
                        }))

                // 4. Tắt HTTP Basic và form login mặc định
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable());

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(corsAllowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        configuration.setAllowedOriginPatterns(origins.isEmpty() ? List.of("*") : origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Set-Cookie"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    // 4. Mã hóa mật khẩu bằng BCrypt
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
