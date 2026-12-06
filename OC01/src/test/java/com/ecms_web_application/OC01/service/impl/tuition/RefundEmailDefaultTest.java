package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.dto.request.tuition.RefundInvoiceRequest;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Lead;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.entity.enums.PaymentMethod;
import com.ecms_web_application.OC01.entity.enums.RequestStatus;
import com.ecms_web_application.OC01.entity.enums.RequestType;
import com.ecms_web_application.OC01.entity.request.Request;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.AuditLogService;
import com.ecms_web_application.OC01.service.EnrollmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Email nhận xác nhận hoàn tiền: để trống thì lấy mặc định từ hóa đơn gốc / hồ sơ học viên / lead.
 */
@ExtendWith(MockitoExtension.class)
class RefundEmailDefaultTest {

    private static final Long INVOICE_ID = 71L;
    private static final Long REFUND_ID = 72L;
    private static final Long COURSE_ID = 34L;
    private static final Long STUDENT_ID = 5L;
    private static final Long LEAD_ID = 12L;
    private static final Long REQUEST_ID = 88L;
    private static final Long ADMIN_ID = 1L;
    private static final BigDecimal PAID_AMOUNT = new BigDecimal("1500000");

    @Mock InvoiceRepository invoiceRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock LeadRepository leadRepository;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock EnrollmentService enrollmentService;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock AuditLogService auditLogService;
    @Mock RequestRepository requestRepository;

    @InjectMocks TuitionServiceImpl service;

    private Invoice original;
    private Course course;

    @BeforeEach
    void setUp() {
        login();
        course = new Course();
        course.setId(COURSE_ID);
        course.setCode("CRS-REFUND");
        course.setTitle("Khóa hoàn tiền");
        course.setCourseType(CourseType.OFFLINE);
        course.setEndDate(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(10));

        original = new Invoice();
        original.setId(INVOICE_ID);
        original.setInvoiceCode("INV-REFUND-0001");
        original.setType(InvoiceType.TUITION_PAYMENT);
        original.setStatus(InvoiceStatus.PAID);
        original.setAmount(PAID_AMOUNT);
        original.setCourseId(COURSE_ID);
        original.setStudentId(STUDENT_ID);
        original.setPaidAt(LocalDateTime.now().minusDays(3));

        lenient().when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.of(approvedRequest()));
        lenient().when(invoiceRepository.existsByOriginalInvoiceId(INVOICE_ID)).thenReturn(false);
        lenient().when(invoiceRepository.findByIdForUpdate(INVOICE_ID)).thenReturn(Optional.of(original));
        lenient().when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        lenient().when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice invoice = invocation.getArgument(0);
            invoice.setId(REFUND_ID);
            return invoice;
        });
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void usesOriginalInvoiceEmailWhenRequestEmailIsBlank() {
        original.setPayerEmail("hoadon@example.com");
        RefundInvoiceRequest request = refundRequest("   ");

        Invoice refund = recordAndCapture(request);

        assertEquals("hoadon@example.com", refund.getPayerEmail());
    }

    @Test
    void fallsBackToStudentEmailWhenInvoiceHasNoEmail() {
        Student student = new Student();
        student.setId(STUDENT_ID);
        student.setEmail("hocvien@example.com");
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));

        Invoice refund = recordAndCapture(refundRequest(null));

        assertEquals("hocvien@example.com", refund.getPayerEmail());
    }

    @Test
    void fallsBackToLeadEmailWhenInvoiceHasNoStudentEmail() {
        original.setStudentId(null);
        original.setLeadId(LEAD_ID);
        Lead lead = new Lead();
        lead.setId(LEAD_ID);
        lead.setEmail("khachhang@example.com");
        when(leadRepository.findById(LEAD_ID)).thenReturn(Optional.of(lead));

        Invoice refund = recordAndCapture(refundRequest(null));

        assertEquals("khachhang@example.com", refund.getPayerEmail());
    }

    @Test
    void blocksWhenNoEmailCanBeResolved() {
        original.setStudentId(null);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.recordApprovedRefund(INVOICE_ID, refundRequest(null)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verify(invoiceRepository, never()).save(any());
    }

    private Invoice recordAndCapture(RefundInvoiceRequest request) {
        service.recordApprovedRefund(INVOICE_ID, request);
        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        return captor.getValue();
    }

    private RefundInvoiceRequest refundRequest(String payerEmail) {
        RefundInvoiceRequest request = new RefundInvoiceRequest();
        request.setAmount(PAID_AMOUNT);
        request.setPaymentMethod(PaymentMethod.BANK_TRANSFER);
        request.setTransactionReference("TXN-REFUND-001");
        request.setReason("Học viên hủy khóa");
        request.setProofUrl("/proofs/refund.png");
        request.setPayerName("Người nhận");
        request.setPayerEmail(payerEmail);
        request.setPayerPhone("0900000000");
        request.setRefundedAt(LocalDateTime.now().minusHours(1));
        return request;
    }

    private Request approvedRequest() {
        Request approved = new Request();
        approved.setId(REQUEST_ID);
        approved.setRequestCode("REQ-REFUND-0001");
        approved.setRequestType(RequestType.INVOICE_REFUND);
        approved.setRequesterId(91L);
        approved.setTargetEntityType("INVOICE");
        approved.setTargetEntityId(INVOICE_ID);
        approved.setStatus(RequestStatus.APPROVED);
        Map<String, Object> payload = new HashMap<>();
        payload.put("amount", PAID_AMOUNT);
        payload.put("reason", "Học viên hủy khóa");
        approved.setPayload(payload);
        approved.setCreatedAt(LocalDateTime.now().minusHours(1));
        approved.setResolvedAt(LocalDateTime.now().minusMinutes(30));
        approved.setResolvedBy(ADMIN_ID);
        return approved;
    }

    private void login() {
        Role role = new Role();
        role.setCode("ADMIN");
        Account admin = new Account();
        admin.setId(ADMIN_ID);
        admin.setRole(role);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of()));
    }
}
