package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.dto.request.tuition.CreateInvoiceFromLeadRequest;
import com.ecms_web_application.OC01.dto.response.tuition.CreateInvoiceFromLeadResponse;
import com.ecms_web_application.OC01.dto.response.tuition.PaymentLinkResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Lead;
import com.ecms_web_application.OC01.entity.LeadInteraction;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseType;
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
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.AuditLogService;
import com.ecms_web_application.OC01.service.EnrollmentService;
import com.ecms_web_application.OC01.service.NotificationService;
import com.ecms_web_application.OC01.service.request.RequestService;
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

/** Quản lý tư vấn (CONSULTANT_MANAGER) được tạo hóa đơn từ Lead như TVV. */
@ExtendWith(MockitoExtension.class)
class ConsultantManagerInvoiceHappyPathTest {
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
    private static final Long MANAGER_ID = 92L;
    private static final Long NEW_INVOICE_ID = 56L;

    private final Lead lead = new Lead();
    private final Course course = new Course();
    private final PaymentLinkResponse link = new PaymentLinkResponse(
            "https://pay.test/link", "customer@example.com", LocalDateTime.now().plusHours(24), true, null);

    @BeforeEach
    void setUp() {
        Role managerRole = new Role();
        managerRole.setCode("CONSULTANT_MANAGER");
        Account manager = new Account();
        manager.setId(MANAGER_ID);
        manager.setRole(managerRole);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(manager, "", manager.getAuthorities()));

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

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void managerCreatesCashInvoiceForNewLead() {
        when(invoiceRepository.existsByLeadIdAndCourseIdAndTypeAndStatusIn(
                eq(LEAD_ID), eq(COURSE_ID), eq(InvoiceType.TUITION_PAYMENT), anyList())).thenReturn(false);

        CreateInvoiceFromLeadResponse response = service.createInvoiceFromLead(
                request(PaymentMethod.CASH, null, "/uploads/cash-proof.jpg"));

        Invoice invoice = capturedInvoice();
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        assertEquals(PaymentMethod.CASH, invoice.getPaymentMethod());
        assertEquals(MANAGER_ID, invoice.getCreatedBy());
        assertEquals(MANAGER_ID, invoice.getConfirmedBy());
        assertNull(response.paymentLink());
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoicePaidEvent paid
                && NEW_INVOICE_ID.equals(paid.invoiceId()) && !paid.sendDefaultNotification()));
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof InvoiceCreatedFromLeadEvent created
                && NEW_INVOICE_ID.equals(created.invoiceId())
                && !created.hadStudentAtCreation()
                && created.studentIdAtCreation() == null));
    }

    @Test
    void managerCreatesBankTransferInvoiceAndQueuesPaymentEmail() {
        when(invoiceRepository.existsByLeadIdAndCourseIdAndTypeAndStatusIn(
                eq(LEAD_ID), eq(COURSE_ID), eq(InvoiceType.TUITION_PAYMENT), anyList())).thenReturn(false);
        when(paymentLinkService.queuePaymentLinkFromLead(NEW_INVOICE_ID, "customer@example.com")).thenReturn(link);

        CreateInvoiceFromLeadResponse response = service.createInvoiceFromLead(
                request(PaymentMethod.BANK_TRANSFER, "customer@example.com", null));

        Invoice invoice = capturedInvoice();
        assertEquals(InvoiceStatus.PENDING, invoice.getStatus());
        assertEquals(PaymentMethod.BANK_TRANSFER, invoice.getPaymentMethod());
        assertEquals(MANAGER_ID, invoice.getCreatedBy());
        assertEquals(link, response.paymentLink());
        verify(paymentLinkService).queuePaymentLinkFromLead(NEW_INVOICE_ID, "customer@example.com");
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
