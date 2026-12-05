package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.dto.request.tuition.CreateInvoiceFromLeadRequest;
import com.ecms_web_application.OC01.dto.response.tuition.CreateInvoiceFromLeadResponse;
import com.ecms_web_application.OC01.dto.response.tuition.PaymentLinkResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Lead;
import com.ecms_web_application.OC01.entity.LeadInteraction;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.entity.enums.PaymentMethod;
import com.ecms_web_application.OC01.event.InvoiceCreatedFromLeadEvent;
import com.ecms_web_application.OC01.event.InvoicePaidEvent;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.PaymentWebhookLogRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.AuditLogService;
import com.ecms_web_application.OC01.service.EnrollmentService;
import com.ecms_web_application.OC01.service.NotificationService;
import com.ecms_web_application.OC01.service.request.RequestService;
import com.ecms_web_application.OC01.repository.RequestRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Happy path tạo hóa đơn từ Lead bởi tư vấn viên (role CONSULTANT):
 * 1/2 = khách mới (Lead chưa có hồ sơ học viên), 3/4 = học viên cũ (Lead đã/gắn được studentId).
 */
@ExtendWith(MockitoExtension.class)
class ConsultantInvoiceHappyPathTest {
    @Mock InvoiceRepository invoiceRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock LeadRepository leadRepository;
    @Mock AccountRepository accountRepository;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock EnrollmentService enrollmentService;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock TuitionPaymentLinkService paymentLinkService;
    @Mock AuditLogService auditLogService;
    @Mock NotificationService notificationService;
    @Mock SimpMessagingTemplate messagingTemplate;
    @Mock RequestService requestService;
    @Mock RequestRepository requestRepository;
    @Mock PaymentWebhookLogRepository paymentWebhookLogRepository;
    @InjectMocks TuitionServiceImpl service;

    private static final Long LEAD_ID = 12L;
    private static final Long COURSE_ID = 34L;
    private static final Long CONSULTANT_ID = 91L;
    private static final Long OLD_STUDENT_ID = 7L;
    private static final Long NEW_INVOICE_ID = 56L;

    private final Lead lead = new Lead();
    private final Course course = new Course();
    private final Student oldStudent = new Student();
    private final PaymentLinkResponse link = new PaymentLinkResponse(
            "https://pay.test/link", "customer@example.com", LocalDateTime.now().plusHours(24), true, null);

    @BeforeEach
    void setUp() {
        Role consultantRole = new Role();
        consultantRole.setCode("CONSULTANT");
        Account consultant = new Account();
        consultant.setId(CONSULTANT_ID);
        consultant.setRole(consultantRole);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(consultant, "", consultant.getAuthorities()));

        lead.setId(LEAD_ID);
        lead.setStatus("CONSULTED");
        lead.setCourseId(COURSE_ID);
        lead.setEmail("lead@example.com");
        lead.setPhone("0900000000");
        lead.setFullName("Khách hàng mới");
        LeadInteraction interested = new LeadInteraction();
        interested.setResult("INTERESTED");
        interested.setCreatedAt(LocalDateTime.now());
        lead.setInteractions(List.of(interested));

        course.setId(COURSE_ID);
        course.setCourseType(CourseType.OFFLINE);
        course.setPrice(new BigDecimal("1250000.00"));
        course.setTitle("Khóa OFFLINE");
        course.setMaxStudents(20);
        course.setCurrentStudents(0);

        oldStudent.setId(OLD_STUDENT_ID);
        oldStudent.setFullName("Học viên cũ");
        oldStudent.setEmail("old.student@example.com");
        oldStudent.setPhone("0900000000");

        // Dùng chung cho cả 4 case: lead/course hợp lệ, còn chỗ, lưu hóa đơn và enrich response.
        when(leadRepository.findById(LEAD_ID)).thenReturn(Optional.of(lead));
        when(courseRepository.findByIdForUpdate(COURSE_ID)).thenReturn(Optional.of(course));
        when(invoiceRepository.countEffectiveTuitionInvoicesByCourse(
                eq(COURSE_ID), eq(InvoiceType.TUITION_PAYMENT), eq(InvoiceStatus.PENDING),
                eq(InvoiceStatus.PAID), eq(InvoiceType.REFUND), any(LocalDateTime.class), isNull()))
                .thenReturn(0L);
        when(enrollmentRepository.countByCourseIdAndStatusIn(eq(COURSE_ID), anyList())).thenReturn(0L);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice saved = invocation.getArgument(0);
            saved.setId(NEW_INVOICE_ID);
            return saved;
        });
        when(leadRepository.findAllById(anySet())).thenReturn(List.of(lead));
        when(courseRepository.findAllById(anySet())).thenReturn(List.of(course));
    }

    private void stubOldStudentChecks() {
        when(studentRepository.findAllById(anySet())).thenReturn(List.of(oldStudent));
        when(enrollmentRepository.existsByCourseIdAndStudentIdAndStatusNot(
                COURSE_ID, OLD_STUDENT_ID, EnrollmentStatus.TERMINATED)).thenReturn(false);
        when(invoiceRepository.existsByStudentIdAndCourseIdAndTypeAndStatusIn(
                eq(OLD_STUDENT_ID), eq(COURSE_ID), eq(InvoiceType.TUITION_PAYMENT), anyList())).thenReturn(false);
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    /** Case 1: TVV tạo hóa đơn chuyển khoản cho khách hàng + xếp email thanh toán. */
    @Test
    void bankTransferForNewLead_createsPendingInvoiceAndQueuesPaymentEmail() {
        when(invoiceRepository.existsByLeadIdAndCourseIdAndTypeAndStatusIn(
                eq(LEAD_ID), eq(COURSE_ID), eq(InvoiceType.TUITION_PAYMENT), anyList())).thenReturn(false);
        when(paymentLinkService.queuePaymentLinkFromLead(NEW_INVOICE_ID, "customer@example.com")).thenReturn(link);

        CreateInvoiceFromLeadResponse response = service.createInvoiceFromLead(
                request(PaymentMethod.BANK_TRANSFER, "customer@example.com", null));

        Invoice invoice = capturedInvoice();
        assertEquals(InvoiceStatus.PENDING, invoice.getStatus());
        assertEquals(PaymentMethod.BANK_TRANSFER, invoice.getPaymentMethod());
        assertEquals(LEAD_ID, invoice.getLeadId());
        assertNull(invoice.getStudentId(), "Khách mới chưa có hồ sơ học viên");
        assertEquals(CONSULTANT_ID, invoice.getCreatedBy());
        assertNotNull(invoice.getDueAt());
        assertNull(invoice.getPaidAt());
        assertEquals(link, response.paymentLink());
        verify(paymentLinkService).queuePaymentLinkFromLead(NEW_INVOICE_ID, "customer@example.com");
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoiceCreatedFromLeadEvent created
                && NEW_INVOICE_ID.equals(created.invoiceId())
                && !created.hadStudentAtCreation()
                && created.studentIdAtCreation() == null));
        verify(eventPublisher, never()).publishEvent(argThat((Object e) -> e instanceof InvoicePaidEvent));
        verify(leadRepository, never()).save(any());
    }

    /** Case 2: TVV tạo hóa đơn tiền mặt cho khách hàng. */
    @Test
    void cashForNewLead_createsPaidInvoiceWithProofAndPublishesEnrollmentEvent() {
        when(invoiceRepository.existsByLeadIdAndCourseIdAndTypeAndStatusIn(
                eq(LEAD_ID), eq(COURSE_ID), eq(InvoiceType.TUITION_PAYMENT), anyList())).thenReturn(false);

        CreateInvoiceFromLeadResponse response = service.createInvoiceFromLead(
                request(PaymentMethod.CASH, null, "  /uploads/cash-proof.jpg  "));

        Invoice invoice = capturedInvoice();
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        assertEquals(PaymentMethod.CASH, invoice.getPaymentMethod());
        assertEquals(LEAD_ID, invoice.getLeadId());
        assertNull(invoice.getStudentId());
        assertEquals("/uploads/cash-proof.jpg", invoice.getPaymentProofUrl());
        assertEquals(CONSULTANT_ID, invoice.getConfirmedBy());
        assertNotNull(invoice.getPaidAt());
        assertNull(invoice.getDueAt());
        assertNull(response.paymentLink());
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoicePaidEvent paid
                && NEW_INVOICE_ID.equals(paid.invoiceId()) && !paid.sendDefaultNotification()));
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoiceCreatedFromLeadEvent created
                && NEW_INVOICE_ID.equals(created.invoiceId())
                && !created.hadStudentAtCreation()
                && created.studentIdAtCreation() == null));
        verifyNoInteractions(paymentLinkService);
    }

    /** Case 3: TVV tạo hóa đơn chuyển khoản cho học viên cũ (không xếp email link). */
    @Test
    void bankTransferForExistingStudent_linksStudentAndQueuesPaymentEmail() {
        lead.setStudentId(OLD_STUDENT_ID);
        when(studentRepository.findById(OLD_STUDENT_ID)).thenReturn(Optional.of(oldStudent));
        stubOldStudentChecks();
        CreateInvoiceFromLeadResponse response = service.createInvoiceFromLead(
                request(PaymentMethod.BANK_TRANSFER, "old.student@example.com", null));

        Invoice invoice = capturedInvoice();
        assertEquals(InvoiceStatus.PENDING, invoice.getStatus());
        assertEquals(OLD_STUDENT_ID, invoice.getStudentId(), "Hóa đơn phải gắn học viên cũ");
        assertEquals(LEAD_ID, invoice.getLeadId());
        assertNull(response.paymentLink(), "Học viên cũ không nhận email link; link nằm trong thông báo chuông");
        verifyNoInteractions(paymentLinkService);
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoiceCreatedFromLeadEvent created
                && NEW_INVOICE_ID.equals(created.invoiceId())
                && created.hadStudentAtCreation()
                && OLD_STUDENT_ID.equals(created.studentIdAtCreation())));
        verify(eventPublisher, never()).publishEvent(argThat((Object e) -> e instanceof InvoicePaidEvent));
        verify(leadRepository, never()).save(any());
    }

    /** Case 4: TVV tạo hóa đơn tiền mặt cho học viên cũ (khớp qua email, tự gắn studentId vào lead). */
    @Test
    void cashForExistingStudentMatchedByEmail_linksStudentAndPublishesEnrollmentEvent() {
        lead.setEmail("old.student@example.com");
        when(studentRepository.findByEmailIgnoreCase("old.student@example.com"))
                .thenReturn(Optional.of(oldStudent));
        stubOldStudentChecks();

        CreateInvoiceFromLeadResponse response = service.createInvoiceFromLead(
                request(PaymentMethod.CASH, null, "/uploads/cash-old.jpg"));

        Invoice invoice = capturedInvoice();
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        assertEquals(OLD_STUDENT_ID, invoice.getStudentId(), "Hóa đơn phải gắn học viên cũ");
        assertEquals("/uploads/cash-old.jpg", invoice.getPaymentProofUrl());
        assertNull(response.paymentLink());
        assertEquals(OLD_STUDENT_ID, lead.getStudentId(), "Lead phải được gắn với học viên cũ");
        verify(leadRepository).save(lead);
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoicePaidEvent paid
                && NEW_INVOICE_ID.equals(paid.invoiceId()) && !paid.sendDefaultNotification()));
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoiceCreatedFromLeadEvent created
                && NEW_INVOICE_ID.equals(created.invoiceId())
                && created.hadStudentAtCreation()
                && OLD_STUDENT_ID.equals(created.studentIdAtCreation())));
        verifyNoInteractions(paymentLinkService);
    }

    private Invoice capturedInvoice() {
        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        return captor.getValue();
    }

    private CreateInvoiceFromLeadRequest request(PaymentMethod method, String email, String proofUrl) {
        CreateInvoiceFromLeadRequest request = new CreateInvoiceFromLeadRequest();
        request.setLeadId(LEAD_ID);
        request.setPaymentMethod(method);
        request.setEmail(email);
        request.setProofUrl(proofUrl);
        return request;
    }
}
