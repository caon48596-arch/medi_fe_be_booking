package com.emedical.booking.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;

public final class SecurityHelper {

    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_DOCTOR = "ROLE_DOCTOR";
    public static final String ROLE_STAFF_MEMBER = "ROLE_STAFF";
    public static final String ROLE_USER = "ROLE_USER";

    private SecurityHelper() {
    }

    public static void requireAuthenticated(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để tiếp tục");
        }
    }

    public static boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }

    public static boolean isAdmin(Authentication authentication) {
        return hasRole(authentication, ROLE_ADMIN);
    }

    public static boolean isDoctor(Authentication authentication) {
        return hasRole(authentication, ROLE_DOCTOR);
    }

    public static boolean isStaffMember(Authentication authentication) {
        return hasRole(authentication, ROLE_STAFF_MEMBER);
    }

    public static boolean isStaff(Authentication authentication) {
        return isAdmin(authentication) || isDoctor(authentication);
    }

    public static void requireStaffOrAdmin(Authentication authentication) {
        requireAuthenticated(authentication);
        if (!isAdmin(authentication) && !isStaffMember(authentication)) {
            throw new AccessDeniedException("Chỉ nhân viên quầy/CSKH hoặc quản trị viên mới có quyền thực hiện thao tác này");
        }
    }

    public static void requireAdmin(Authentication authentication) {
        requireAuthenticated(authentication);
        if (!isAdmin(authentication)) {
            throw new AccessDeniedException("Chỉ quản trị viên mới có quyền thực hiện thao tác này");
        }
    }

    public static void requireDoctorOrAdmin(Authentication authentication, String message) {
        requireAuthenticated(authentication);
        if (!isStaff(authentication)) {
            throw new AccessDeniedException(message);
        }
    }
}
