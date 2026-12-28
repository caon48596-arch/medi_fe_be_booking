package com.emedical.booking.util;

import java.util.List;
import java.util.Locale;

public final class ClinicSpecialty {

    public static final String CODE_INTERNAL = "INTERNAL";
    public static final String INTERNAL = "Nội tổng quát";
    public static final String CODE_PEDIATRICS = "PEDIATRICS";
    public static final String PEDIATRICS = "Nhi";

    public static final List<String> ALLOWED_SPECIALTIES = List.of(INTERNAL, PEDIATRICS);

    private ClinicSpecialty() {
    }

    public static boolean isAllowed(String specialty) {
        if (specialty == null || specialty.isBlank()) {
            return false;
        }
        String normalized = specialty.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        return "nội tổng quát".equals(normalized) || "nhi".equals(normalized);
    }

    public static String normalizeAndValidate(String raw) {
        if (raw == null || raw.isBlank()) {
            return INTERNAL;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if ("nội tổng quát".equals(normalized) || "khoa nội tổng quát".equals(normalized)) {
            return INTERNAL;
        }
        if ("nhi".equals(normalized) || "nhi khoa".equals(normalized) || "khoa nhi".equals(normalized)) {
            return PEDIATRICS;
        }
        throw new RuntimeException(
                "Chuyên khoa không hợp lệ. Phòng khám Đa khoa An Tâm chỉ tiếp nhận 2 khoa: Nội tổng quát và Nhi");
    }

    public static boolean matches(String doctorSpecialty, String requestedSpecialty) {
        if (requestedSpecialty == null || requestedSpecialty.isBlank()
                || "ALL".equalsIgnoreCase(requestedSpecialty.trim())
                || "Đa khoa".equalsIgnoreCase(requestedSpecialty.trim())) {
            return true;
        }
        if (doctorSpecialty == null) {
            return false;
        }
        String docSpec = doctorSpecialty.trim().toLowerCase(Locale.ROOT);
        String target = requestedSpecialty.trim().toLowerCase(Locale.ROOT);
        String strippedTarget = target.replaceFirst("^khoa\\s+", "").trim();
        return docSpec.equals(target) || docSpec.contains(strippedTarget);
    }
}
