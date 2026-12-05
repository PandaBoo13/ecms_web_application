package com.ecms_web_application.OC01.controller;

import com.ecms_web_application.OC01.dto.request.PublicLeadRegisterRequest;
import com.ecms_web_application.OC01.dto.response.RequestResponse;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.LeadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Endpoint đăng ký tư vấn công khai (landing page — khách chưa đăng nhập).
 */
@RestController
@RequestMapping("/api/public/leads")
@RequiredArgsConstructor
public class PublicLeadController {

    private final LeadService leadService;
    private final StudentRepository studentRepository;

    /**
     * POST /api/public/leads/register — guest gửi form đăng ký tư vấn.
     */
    @PostMapping("/register")
    public ResponseEntity<RequestResponse> register(
            @Valid @RequestBody PublicLeadRegisterRequest request) {
        Long leadId = leadService.registerPublicLead(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RequestResponse(leadId,
                        "Đăng ký tư vấn thành công. Bộ phận tư vấn sẽ liên hệ với bạn trong thời gian sớm nhất."));
    }

    /**
     * GET /api/public/leads/check-contact?phone=...&email=...
     * Kiểm tra SĐT / email có trùng với học viên cũ không.
     * Trả về hint để frontend hiển thị cảnh báo "Bạn đã từng học ở đây" và nút Đăng nhập.
     * KHÔNG trả về thông tin nhạy cảm — chỉ isExistingStudent + maskedName.
     */
    @GetMapping("/check-contact")
    public ResponseEntity<RequestResponse> checkContact(
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String email
    ) {
        Optional<Student> found = Optional.empty();
        if (phone != null && !phone.isBlank()) {
            String normalizedPhone = phone.trim().replaceAll("[^0-9+]", "");
            found = studentRepository.findByPhone(normalizedPhone);
        }
        if (found.isEmpty() && email != null && !email.isBlank()) {
            found = studentRepository.findByEmailIgnoreCase(email.trim().toLowerCase());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        if (found.isPresent()) {
            Student s = found.get();
            result.put("isExistingStudent", true);
            result.put("maskedName", maskName(s.getFullName()));
            result.put("studentStatus", s.getStatus() != null ? s.getStatus() : "ACTIVE");
        } else {
            result.put("isExistingStudent", false);
        }
        return ResponseEntity.ok(new RequestResponse(result, "OK"));
    }

    /** Mask tên: "Nguyễn Hữu Cảnh" → "N*** H* C***" */
    private String maskName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "***";
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String w = parts[i];
            if (w.length() <= 1) { sb.append(w); }
            else { sb.append(w.charAt(0)).append("*".repeat(Math.min(w.length() - 1, 3))); }
            if (i < parts.length - 1) sb.append(' ');
        }
        return sb.toString();
    }
}
