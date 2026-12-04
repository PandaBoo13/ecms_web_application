package com.ecms_web_application.OC01.controller;

import com.ecms_web_application.OC01.dto.request.PublicLeadRegisterRequest;
import com.ecms_web_application.OC01.dto.request.PublicStatusLookupRequest;
import com.ecms_web_application.OC01.dto.response.PublicStatusLookupResponse;
import com.ecms_web_application.OC01.dto.response.RequestResponse;
import com.ecms_web_application.OC01.entity.Lead;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.service.LeadService;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/**
 * Endpoint đăng ký tư vấn công khai (landing page — khách chưa đăng nhập).
 *
 * Form "Đăng ký tư vấn" trên studying web gọi endpoint này thay vì POST /api/leads
 * (endpoint admin yêu cầu đăng nhập + role), nhờ đó guest không bị 401
 * và không kích hoạt flow refresh-token vô nghĩa.
 *
 * Chỉ trả về id Lead mới — không lộ dữ liệu nội bộ (consultant, interactions...).
 */
@RestController
@RequestMapping("/api/public/leads")
@RequiredArgsConstructor
public class PublicLeadController {

    private final LeadService leadService;
    private final LeadRepository leadRepository;
    private final StudentRepository studentRepository;

    /**
     * POST /api/public/leads/register — guest gửi form đăng ký tư vấn.
     * Chỉ cần Email HOẶC Số điện thoại; status/channel/source do service tự gán.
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
     * POST /api/public/leads/lookup — tra cứu đúng hồ sơ theo email hoặc số điện thoại.
     * Chỉ trả các trường cần cho màn hình trạng thái, không trả email, điện thoại,
     * ghi chú hoặc dữ liệu nội bộ của tư vấn viên.
     */
    @PostMapping("/lookup")
    public ResponseEntity<RequestResponse> lookup(@Valid @RequestBody PublicStatusLookupRequest request) {
        String identifier = request.getIdentifier().trim();
        String email = "";
        String phoneLast9 = "";

        if (identifier.contains("@")) {
            if (!identifier.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Email không đúng định dạng");
            }
            email = identifier.toLowerCase(Locale.ROOT);
        } else {
            if (!identifier.matches("^[0-9+()\\s.-]+$")) {
                throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Số điện thoại không đúng định dạng");
            }
            String digits = identifier.replaceAll("\\D", "");
            if (digits.length() < 9 || digits.length() > 12) {
                throw new ErrorHandler(HttpStatus.BAD_REQUEST, "Số điện thoại không đúng định dạng");
            }
            phoneLast9 = digits.substring(digits.length() - 9);
        }

        final String queryEmail = email;
        final String queryPhoneLast9 = phoneLast9;
        List<PublicStatusLookupResponse.LeadRecord> leads = leadRepository
                .findPublicLookupMatches(queryEmail, queryPhoneLast9)
                .stream()
                .map(PublicLeadController::toPublicLeadRecord)
                .toList();
        List<PublicStatusLookupResponse.StudentRecord> students = studentRepository
                .findPublicLookupMatches(queryEmail, queryPhoneLast9)
                .stream()
                .map(PublicLeadController::toPublicStudentRecord)
                .toList();

        return ResponseEntity.ok(new RequestResponse(
                new PublicStatusLookupResponse(leads, students), "Tra cứu hồ sơ thành công"));
    }

    private static PublicStatusLookupResponse.LeadRecord toPublicLeadRecord(Lead lead) {
        return new PublicStatusLookupResponse.LeadRecord(
                lead.getId(), lead.getFullName(), lead.getStatus(), lead.getCreatedAt());
    }

    private static PublicStatusLookupResponse.StudentRecord toPublicStudentRecord(Student student) {
        return new PublicStatusLookupResponse.StudentRecord(
                student.getId(), student.getStudentCode(), student.getFullName(), student.getStatus(),
                student.getUserId() != null, student.getCreatedAt());
    }
}
