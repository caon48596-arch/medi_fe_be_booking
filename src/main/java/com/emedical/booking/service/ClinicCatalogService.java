package com.emedical.booking.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.emedical.booking.entity.ClinicDepartment;
import com.emedical.booking.entity.ClinicDisease;
import com.emedical.booking.entity.ClinicSymptom;
import com.emedical.booking.repository.ClinicDepartmentRepository;
import com.emedical.booking.repository.ClinicDiseaseRepository;
import com.emedical.booking.repository.ClinicSymptomRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class ClinicCatalogService {

    public static final String CODE_INTERNAL = "INTERNAL";
    public static final String NAME_INTERNAL = "Nội tổng quát";
    public static final String CODE_PEDIATRICS = "PEDIATRICS";
    public static final String NAME_PEDIATRICS = "Nhi";

    public static final String DISCLAIMER =
            "Hệ thống chỉ gợi ý khoa phù hợp, KHÔNG tự chẩn đoán bệnh. Bác sĩ mới là người thăm khám và kết luận.";

    public static final String EMERGENCY_WARNING_MESSAGE =
            "CẢNH BÁO DẤU HIỆU NGUY HIỂM: Vui lòng đi cấp cứu ngay (gọi 115 hoặc đến cơ sở y tế gần nhất), không chờ lịch khám thông thường!";

    public static final List<String> DEFAULT_EMERGENCY_SYMPTOMS = List.of(
            "khó thở",
            "đau ngực",
            "co giật",
            "li bì",
            "nôn liên tục",
            "chảy máu",
            "thở rút lõm ngực",
            "thở nhanh",
            "bỏ bú hoặc không uống được",
            "đau bụng dữ dội");

    private final ClinicDepartmentRepository departmentRepository;
    private final ClinicDiseaseRepository diseaseRepository;
    private final ClinicSymptomRepository symptomRepository;

    public void seedDefaultCatalogIfEmpty() {
        if (departmentRepository.count() > 0) {
            return;
        }
        log.info("Khởi tạo danh mục Khoa -> Bệnh -> Triệu chứng mặc định cho Phòng khám Đa khoa An Tâm...");

        ClinicDepartment internalDept = departmentRepository.save(ClinicDepartment.builder()
                .code("INTERNAL")
                .name("Nội tổng quát")
                .description("Khám, theo dõi huyết áp, đường huyết, hô hấp, tiêu hóa và tư vấn tái khám cho người lớn.")
                .active(true)
                .build());

        seedDisease(internalDept, "Tăng huyết áp", "thường không có triệu chứng", List.of(
                new SeedSymptom("đau đầu", false),
                new SeedSymptom("chóng mặt", false),
                new SeedSymptom("hồi hộp", false)));
        seedDisease(internalDept, "Tiểu đường", null, List.of(
                new SeedSymptom("khát nhiều", false),
                new SeedSymptom("tiểu nhiều", false),
                new SeedSymptom("mệt", false),
                new SeedSymptom("sụt cân", false)));
        seedDisease(internalDept, "Viêm dạ dày", null, List.of(
                new SeedSymptom("đau thượng vị", false),
                new SeedSymptom("ợ chua", false),
                new SeedSymptom("buồn nôn", false),
                new SeedSymptom("đầy bụng", false)));
        seedDisease(internalDept, "Viêm phế quản", null, List.of(
                new SeedSymptom("ho", false),
                new SeedSymptom("có đờm", false),
                new SeedSymptom("sốt nhẹ", false),
                new SeedSymptom("khò khè", false)));
        seedDisease(internalDept, "Cúm", null, List.of(
                new SeedSymptom("sốt", false),
                new SeedSymptom("đau mỏi người", false),
                new SeedSymptom("đau họng", false),
                new SeedSymptom("sổ mũi", false)));

        ClinicDepartment pediatricsDept = departmentRepository.save(ClinicDepartment.builder()
                .code("PEDIATRICS")
                .name("Nhi")
                .description("Khám và chăm sóc sức khỏe trẻ em, theo dõi cân nặng, dị ứng và lịch tiêm chủng.")
                .active(true)
                .build());

        seedDisease(pediatricsDept, "Viêm họng", null, List.of(
                new SeedSymptom("sốt", false),
                new SeedSymptom("đau họng", false),
                new SeedSymptom("bỏ ăn", false)));
        seedDisease(pediatricsDept, "Viêm tiểu phế quản", null, List.of(
                new SeedSymptom("ho", false),
                new SeedSymptom("khò khè", false),
                new SeedSymptom("thở nhanh", true),
                new SeedSymptom("bú kém", false)));
        seedDisease(pediatricsDept, "Tiêu chảy cấp", null, List.of(
                new SeedSymptom("đi ngoài lỏng nhiều lần", false),
                new SeedSymptom("nôn", false),
                new SeedSymptom("khát", false)));
        seedDisease(pediatricsDept, "Tay chân miệng", null, List.of(
                new SeedSymptom("sốt", false),
                new SeedSymptom("loét miệng", false),
                new SeedSymptom("nổi mụn nước ở tay, chân", false)));
        seedDisease(pediatricsDept, "Sốt xuất huyết", null, List.of(
                new SeedSymptom("sốt cao", false),
                new SeedSymptom("đau đầu", false),
                new SeedSymptom("chấm xuất huyết", false),
                new SeedSymptom("mệt lả", false)));

        log.info("Hoàn tất khởi tạo danh mục 2 khoa, 10 bệnh và danh sách triệu chứng.");
    }

    private void seedDisease(ClinicDepartment dept, String name, String note, List<SeedSymptom> symptoms) {
        ClinicDisease disease = diseaseRepository.save(ClinicDisease.builder()
                .department(dept)
                .name(name)
                .note(note)
                .active(true)
                .build());

        for (SeedSymptom sym : symptoms) {
            symptomRepository.save(ClinicSymptom.builder()
                    .disease(disease)
                    .name(sym.name())
                    .emergency(sym.emergency())
                    .active(true)
                    .build());
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getCatalogTree(boolean includeInactive) {
        List<ClinicDepartment> departments = departmentRepository.findAllByOrderByIdAsc();
        List<Map<String, Object>> deptDtos = new ArrayList<>();
        Set<String> allUniqueSymptoms = new LinkedHashSet<>();

        for (ClinicDepartment dept : departments) {
            if (!includeInactive && !dept.isActive()) {
                continue;
            }
            List<ClinicDisease> diseases = diseaseRepository.findByDepartmentIdOrderByIdAsc(dept.getId());
            List<Map<String, Object>> diseaseDtos = new ArrayList<>();

            for (ClinicDisease disease : diseases) {
                if (!includeInactive && !disease.isActive()) {
                    continue;
                }
                List<ClinicSymptom> symptoms = symptomRepository.findByDiseaseIdOrderByIdAsc(disease.getId());
                List<Map<String, Object>> symptomDtos = new ArrayList<>();

                for (ClinicSymptom symptom : symptoms) {
                    if (!includeInactive && !symptom.isActive()) {
                        continue;
                    }
                    allUniqueSymptoms.add(symptom.getName());
                    Map<String, Object> sMap = new LinkedHashMap<>();
                    sMap.put("id", symptom.getId());
                    sMap.put("diseaseId", disease.getId());
                    sMap.put("name", symptom.getName());
                    sMap.put("emergency", symptom.isEmergency());
                    sMap.put("active", symptom.isActive());
                    symptomDtos.add(sMap);
                }

                Map<String, Object> dMap = new LinkedHashMap<>();
                dMap.put("id", disease.getId());
                dMap.put("departmentId", dept.getId());
                dMap.put("name", disease.getName());
                dMap.put("note", disease.getNote());
                dMap.put("active", disease.isActive());
                dMap.put("symptoms", symptomDtos);
                diseaseDtos.add(dMap);
            }

            Map<String, Object> deptMap = new LinkedHashMap<>();
            deptMap.put("id", dept.getId());
            deptMap.put("code", dept.getCode());
            deptMap.put("name", dept.getName());
            deptMap.put("description", dept.getDescription());
            deptMap.put("active", dept.isActive());
            deptMap.put("diseases", diseaseDtos);
            deptDtos.add(deptMap);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("departments", deptDtos);
        result.put("emergencySymptoms", DEFAULT_EMERGENCY_SYMPTOMS);
        result.put("uniqueSymptoms", new ArrayList<>(allUniqueSymptoms));
        result.put("disclaimer", DISCLAIMER);
        result.put("emergencyMessage", EMERGENCY_WARNING_MESSAGE);
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> suggestDepartment(List<String> selectedSymptoms, String freeText) {
        return suggestDepartment(null, null, selectedSymptoms, freeText);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> suggestDepartment(Integer age, List<String> selectedSymptoms, String freeText) {
        return suggestDepartment(age, null, selectedSymptoms, freeText);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> suggestDepartment(
            Integer age,
            Integer ageMonths,
            List<String> selectedSymptoms,
            String freeText) {
        if (age != null && (age < 0 || age > 150)) {
            throw new RuntimeException("Tuổi bệnh nhân không hợp lệ (0 - 150)");
        }
        if (ageMonths != null && (ageMonths < 0 || ageMonths > 11)) {
            throw new RuntimeException("Số tháng tuổi không hợp lệ (0 - 11 tháng)");
        }
        if (age != null && age > 0 && ageMonths != null && ageMonths > 0) {
            throw new RuntimeException("Chỉ nhập số tháng tuổi cho trẻ dưới 1 tuổi (tuổi = 0)");
        }
        List<String> normalizedSelected = new ArrayList<>();
        if (selectedSymptoms != null) {
            for (String item : selectedSymptoms) {
                if (item != null && !item.isBlank()) {
                    normalizedSelected.add(normalizeText(item));
                }
            }
        }
        String normalizedFreeText = normalizeText(freeText);

        Set<String> matchedEmergencySymptoms = new LinkedHashSet<>();
        for (String emergencySign : DEFAULT_EMERGENCY_SYMPTOMS) {
            String normSign = normalizeText(emergencySign);
            if (matchesSymptomInput(normSign, normalizedSelected, normalizedFreeText)) {
                matchedEmergencySymptoms.add(emergencySign);
            }
        }

        Map<String, Integer> departmentScores = new LinkedHashMap<>();
        List<ClinicDepartment> departments = departmentRepository.findAllByOrderByIdAsc();
        for (ClinicDepartment dept : departments) {
            if (!dept.isActive()) {
                continue;
            }
            int score = 0;
            List<ClinicDisease> diseases = diseaseRepository.findByDepartmentIdOrderByIdAsc(dept.getId());
            for (ClinicDisease disease : diseases) {
                if (!disease.isActive()) {
                    continue;
                }
                List<ClinicSymptom> symptoms = symptomRepository.findByDiseaseIdOrderByIdAsc(disease.getId());
                for (ClinicSymptom symptom : symptoms) {
                    if (!symptom.isActive()) {
                        continue;
                    }
                    String normSymptom = normalizeText(symptom.getName());
                    boolean matched = matchesSymptomInput(normSymptom, normalizedSelected, normalizedFreeText);
                    if (matched) {
                        score += 1;
                        if (symptom.isEmergency()) {
                            matchedEmergencySymptoms.add(symptom.getName());
                        }
                    }
                }
            }
            departmentScores.put(dept.getName(), score);
        }

        String suggestedDepartment = null;
        String suggestionBasis;
        String suggestionReason;

        if (ageMonths != null && (age == null || age == 0)) {
            suggestedDepartment = NAME_PEDIATRICS;
            suggestionBasis = "AGE";
            suggestionReason = "Trẻ dưới 1 tuổi (" + ageMonths + " tháng tuổi) được ưu tiên khám tại khoa Nhi.";
        } else if (age != null) {
            if (age < 16) {
                suggestedDepartment = NAME_PEDIATRICS;
                suggestionBasis = "AGE";
                suggestionReason = "Bệnh nhân dưới 16 tuổi (" + age + " tuổi) được ưu tiên khám tại khoa Nhi.";
            } else {
                suggestedDepartment = NAME_INTERNAL;
                suggestionBasis = "AGE";
                suggestionReason = "Bệnh nhân từ 16 tuổi trở lên (" + age + " tuổi) được ưu tiên khám tại khoa Nội tổng quát.";
            }
        } else {
            int bestScore = 0;
            for (Map.Entry<String, Integer> entry : departmentScores.entrySet()) {
                if (entry.getValue() > bestScore) {
                    bestScore = entry.getValue();
                    suggestedDepartment = entry.getKey();
                }
            }
            if (suggestedDepartment != null) {
                suggestionBasis = "SYMPTOMS";
                suggestionReason = "Gợi ý khoa " + suggestedDepartment + " dựa trên triệu chứng đã chọn.";
            } else {
                suggestionBasis = "NONE";
                suggestionReason = "Vui lòng nhập tuổi hoặc chọn triệu chứng để hệ thống gợi ý khoa phù hợp.";
            }
        }

        boolean hasEmergencyWarning = !matchedEmergencySymptoms.isEmpty();

        // Lưu ý nghiệp vụ bắt buộc: chỉ gợi ý khoa phù hợp, KHÔNG trả về tên bệnh hay tự chẩn đoán
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("age", age);
        result.put("ageMonths", ageMonths);
        result.put("suggestedDepartment", suggestedDepartment);
        result.put("suggestionBasis", suggestionBasis);
        result.put("suggestionReason", suggestionReason);
        result.put("departmentScores", departmentScores);
        result.put("hasEmergencyWarning", hasEmergencyWarning);
        result.put("matchedEmergencySymptoms", new ArrayList<>(matchedEmergencySymptoms));
        result.put("emergencyMessage", hasEmergencyWarning ? EMERGENCY_WARNING_MESSAGE : null);
        result.put("disclaimer", DISCLAIMER);
        return result;
    }

    // ==================== ADMIN CRUD: KHOA ====================

    public ClinicDepartment createDepartment(String code, String name, String description, Boolean active) {
        throw new RuntimeException("Phòng khám chỉ hỗ trợ cố định 2 khoa: Nội tổng quát và Nhi. Không được thêm khoa mới.");
    }

    public ClinicDepartment updateDepartment(Long id, String code, String name, String description, Boolean active) {
        ClinicDepartment dept = departmentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy khoa ID: " + id));

        if (code != null && !code.isBlank() && !code.trim().equalsIgnoreCase(dept.getCode())) {
            throw new RuntimeException("Không được đổi mã của 2 khoa cố định Nội tổng quát và Nhi");
        }
        if (name != null && !name.isBlank() && !name.trim().equalsIgnoreCase(dept.getName())) {
            throw new RuntimeException("Không được đổi tên 2 khoa cố định Nội tổng quát và Nhi");
        }
        if (Boolean.FALSE.equals(active)) {
            throw new RuntimeException("Không được ẩn 2 khoa cố định Nội tổng quát và Nhi");
        }
        if (description != null) {
            dept.setDescription(description.trim());
        }
        return departmentRepository.save(dept);
    }

    public void deleteDepartment(Long id) {
        departmentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy khoa ID: " + id));
        throw new RuntimeException("Không được xóa 2 khoa cố định Nội tổng quát và Nhi");
    }

    // ==================== ADMIN CRUD: BỆNH ====================

    public ClinicDisease createDisease(Long departmentId, String name, String note, Boolean active) {
        if (departmentId == null) {
            throw new RuntimeException("Vui lòng chọn khoa cho bệnh lý");
        }
        if (name == null || name.isBlank()) {
            throw new RuntimeException("Tên bệnh không được để trống");
        }
        ClinicDepartment dept = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy khoa ID: " + departmentId));

        return diseaseRepository.save(ClinicDisease.builder()
                .department(dept)
                .name(name.trim())
                .note(note != null && !note.isBlank() ? note.trim() : null)
                .active(active == null || active)
                .build());
    }

    public ClinicDisease updateDisease(Long id, Long departmentId, String name, String note, Boolean active) {
        ClinicDisease disease = diseaseRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bệnh lý ID: " + id));

        if (departmentId != null) {
            ClinicDepartment dept = departmentRepository.findById(departmentId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy khoa ID: " + departmentId));
            disease.setDepartment(dept);
        }
        if (name != null && !name.isBlank()) {
            disease.setName(name.trim());
        }
        if (note != null) {
            disease.setNote(note.isBlank() ? null : note.trim());
        }
        if (active != null) {
            disease.setActive(active);
        }
        return diseaseRepository.save(disease);
    }

    public void deleteDisease(Long id) {
        deleteDisease(id, false);
    }

    public void deleteDisease(Long id, boolean confirm) {
        ClinicDisease disease = diseaseRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bệnh lý ID: " + id));
        List<ClinicSymptom> symptoms = symptomRepository.findByDiseaseIdOrderByIdAsc(id);
        if (!symptoms.isEmpty() && !confirm) {
            throw new RuntimeException(
                    "Bệnh \"" + disease.getName() + "\" vẫn còn " + symptoms.size()
                            + " triệu chứng. Vui lòng xác nhận để xóa cả bệnh và các triệu chứng liên quan.");
        }
        diseaseRepository.delete(disease);
    }

    // ==================== ADMIN CRUD: TRIỆU CHỨNG ====================

    public ClinicSymptom createSymptom(Long diseaseId, String name, Boolean emergency, Boolean active) {
        if (diseaseId == null) {
            throw new RuntimeException("Vui lòng chọn bệnh lý cho triệu chứng");
        }
        if (name == null || name.isBlank()) {
            throw new RuntimeException("Tên triệu chứng không được để trống");
        }
        ClinicDisease disease = diseaseRepository.findById(diseaseId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy bệnh lý ID: " + diseaseId));

        return symptomRepository.save(ClinicSymptom.builder()
                .disease(disease)
                .name(name.trim())
                .emergency(Boolean.TRUE.equals(emergency))
                .active(active == null || active)
                .build());
    }

    public ClinicSymptom updateSymptom(Long id, Long diseaseId, String name, Boolean emergency, Boolean active) {
        ClinicSymptom symptom = symptomRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy triệu chứng ID: " + id));

        if (diseaseId != null) {
            ClinicDisease disease = diseaseRepository.findById(diseaseId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy bệnh lý ID: " + diseaseId));
            symptom.setDisease(disease);
        }
        if (name != null && !name.isBlank()) {
            symptom.setName(name.trim());
        }
        if (emergency != null) {
            symptom.setEmergency(emergency);
        }
        if (active != null) {
            symptom.setActive(active);
        }
        return symptomRepository.save(symptom);
    }

    public void deleteSymptom(Long id) {
        ClinicSymptom symptom = symptomRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy triệu chứng ID: " + id));
        symptomRepository.delete(symptom);
    }

    private boolean matchesSymptomInput(String normTarget, List<String> normalizedSelected, String normalizedFreeText) {
        if (normTarget.isEmpty()) {
            return false;
        }
        for (String sel : normalizedSelected) {
            if (sel.equals(normTarget) || containsWholePhrase(sel, normTarget)) {
                return true;
            }
        }
        return !normalizedFreeText.isEmpty() && containsWholePhrase(normalizedFreeText, normTarget);
    }

    private boolean containsWholePhrase(String text, String phrase) {
        if (text == null || text.isEmpty() || phrase == null || phrase.isEmpty()) {
            return false;
        }
        int idx = 0;
        while ((idx = text.indexOf(phrase, idx)) >= 0) {
            boolean startOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int endIdx = idx + phrase.length();
            boolean endOk = endIdx == text.length() || !Character.isLetterOrDigit(text.charAt(endIdx));
            if (startOk && endOk) {
                return true;
            }
            idx += 1;
        }
        return false;
    }

    private String normalizeText(String input) {
        if (input == null) {
            return "";
        }
        return input.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String generateCodeFromName(String name) {
        String cleaned = name.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        cleaned = cleaned.replaceAll("^_+|_+$", "");
        return cleaned.isEmpty() ? "DEPT_" + System.currentTimeMillis() : cleaned;
    }

    private record SeedSymptom(String name, boolean emergency) {
    }
}
