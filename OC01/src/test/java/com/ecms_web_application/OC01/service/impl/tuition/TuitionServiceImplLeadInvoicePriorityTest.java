package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.dto.request.tuition.OnlineCheckoutRequest;
import com.ecms_web_application.OC01.dto.response.tuition.PublicCheckoutResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Lead;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseStatus;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.exception.ErrorHandler;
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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TuitionServiceImplLeadInvoicePriorityTest {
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

    @BeforeEach
    void loginAsStudent() {
        Account account = new Account();
        account.setId(91L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(account, "", account.getAuthorities()));
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void blocksCheckoutWhenLeadInvoiceReservesTheOnlyFreeSeat() {
        stubStudentOwner();
        stubCourse(19);
        when(invoiceRepository.countEffectiveLeadPendingInvoicesByCourse(
                eq(34L), eq(InvoiceType.TUITION_PAYMENT), eq(InvoiceStatus.PENDING),
                eq(InvoiceType.REFUND), eq(InvoiceStatus.PAID), any(LocalDateTime.class)))
                .thenReturn(1L);
        when(enrollmentRepository.countByCourseIdAndStatusIn(eq(34L), anyList())).thenReturn(19L);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.createOnlineCheckoutInvoice(34L, request("other@example.com")));

        assertEquals(409, error.getStatus().value());
        assertTrue(error.getMessage().contains("ưu tiên"));
        verify(invoiceRepository, never()).save(any());
        verify(leadRepository, never()).save(any());
        verify(notificationService, never()).sendNotification(any());
    }

    @Test
    void allowsCheckoutWhenThereIsStillASeatAfterTheLeadInvoice() {
        stubStudentOwner();
        stubCourse(18);
        when(invoiceRepository.countEffectiveLeadPendingInvoicesByCourse(
                eq(34L), eq(InvoiceType.TUITION_PAYMENT), eq(InvoiceStatus.PENDING),
                eq(InvoiceType.REFUND), eq(InvoiceStatus.PAID), any(LocalDateTime.class)))
                .thenReturn(1L);
        when(enrollmentRepository.countByCourseIdAndStatusIn(eq(34L), anyList())).thenReturn(18L);
        when(invoiceRepository.countEffectiveTuitionInvoicesByCourse(
                eq(34L), eq(InvoiceType.TUITION_PAYMENT), eq(InvoiceStatus.PENDING),
                eq(InvoiceStatus.PAID), eq(InvoiceType.REFUND), any(LocalDateTime.class), isNull()))
                .thenReturn(0L);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice saved = inv.getArgument(0);
            saved.setId(56L);
            return saved;
        });

        assertDoesNotThrow(() -> service.createOnlineCheckoutInvoice(34L, request("other@example.com")));

        verify(invoiceRepository).save(argThat(invoice -> invoice.getStatus() == InvoiceStatus.PENDING
                && invoice.getDueAt() == null && invoice.getStudentId() == 5L));
    }

    @Test
    void allowsCheckoutWhenTheLeadInvoiceIsNoLongerEffective() {
        stubStudentOwner();
        stubCourse(19);
        when(invoiceRepository.countEffectiveLeadPendingInvoicesByCourse(
                eq(34L), eq(InvoiceType.TUITION_PAYMENT), eq(InvoiceStatus.PENDING),
                eq(InvoiceType.REFUND), eq(InvoiceStatus.PAID), any(LocalDateTime.class)))
                .thenReturn(0L);
        when(enrollmentRepository.countByCourseIdAndStatusIn(eq(34L), anyList())).thenReturn(19L);
        when(invoiceRepository.countEffectiveTuitionInvoicesByCourse(
                eq(34L), eq(InvoiceType.TUITION_PAYMENT), eq(InvoiceStatus.PENDING),
                eq(InvoiceStatus.PAID), eq(InvoiceType.REFUND), any(LocalDateTime.class), isNull()))
                .thenReturn(0L);
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice saved = inv.getArgument(0);
            saved.setId(57L);
            return saved;
        });

        assertDoesNotThrow(() -> service.createOnlineCheckoutInvoice(34L, request("other@example.com")));

        verify(invoiceRepository).save(any(Invoice.class));
    }

    @Test
    void guestCanStillReuseTheirOwnLeadInvoice() {
        SecurityContextHolder.clearContext();
        stubCourse(19);
        Lead lead = new Lead();
        lead.setId(12L);
        lead.setEmail("lead@example.com");
        when(accountRepository.findByEmail("lead@example.com")).thenReturn(Optional.empty());
        when(leadRepository.findFirstByEmailOrderByCreatedAtDesc("lead@example.com"))
                .thenReturn(Optional.of(lead));
        Invoice pending = new Invoice();
        pending.setId(77L);
        pending.setInvoiceCode("INV-77");
        pending.setType(InvoiceType.TUITION_PAYMENT);
        pending.setStatus(InvoiceStatus.PENDING);
        pending.setCourseId(34L);
        pending.setLeadId(12L);
        pending.setAmount(new BigDecimal("1000000"));
        when(invoiceRepository.findFirstByLeadIdAndCourseIdAndTypeAndStatusOrderByCreatedAtDesc(
                12L, 34L, InvoiceType.TUITION_PAYMENT, InvoiceStatus.PENDING))
                .thenReturn(Optional.of(pending));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentLinkService.createPaymentToken(77L)).thenReturn("token-77");

        PublicCheckoutResponse response = service.createPublicOnlineCheckout(34L, request("lead@example.com"));

        assertEquals("token-77", response.paymentToken());
        verify(invoiceRepository, never()).countEffectiveLeadPendingInvoicesByCourse(
                anyLong(), any(), any(), any(), any(), any());
        verify(leadRepository, never()).save(any());
        verify(invoiceRepository).save(argThat(invoice -> invoice.getId() == 77L
                && invoice.getStatus() == InvoiceStatus.PENDING && invoice.getDueAt() == null));
    }

    private void stubStudentOwner() {
        Student student = new Student();
        student.setId(5L);
        student.setUserId(91L);
        when(studentRepository.findByUserId(91L)).thenReturn(Optional.of(student));
        when(enrollmentRepository.existsByCourseIdAndStudentIdAndStatusNot(
                34L, 5L, EnrollmentStatus.TERMINATED)).thenReturn(false);
        when(invoiceRepository.findFirstByStudentIdAndCourseIdAndTypeAndStatusOrderByCreatedAtDesc(
                5L, 34L, InvoiceType.TUITION_PAYMENT, InvoiceStatus.PENDING)).thenReturn(Optional.empty());
        when(invoiceRepository.findFirstByStudentIdAndCourseIdAndTypeAndStatusOrderByCreatedAtDesc(
                5L, 34L, InvoiceType.TUITION_PAYMENT, InvoiceStatus.OVERDUE)).thenReturn(Optional.empty());
    }

    private void stubCourse(int currentStudents) {
        Course course = new Course();
        course.setId(34L);
        course.setCourseType(CourseType.OFFLINE);
        course.setStatus(CourseStatus.PUBLISHED);
        course.setPrice(new BigDecimal("1000000"));
        course.setMaxStudents(20);
        course.setCurrentStudents(currentStudents);
        when(courseRepository.findById(34L)).thenReturn(Optional.of(course));
        when(courseRepository.findByIdForUpdate(34L)).thenReturn(Optional.of(course));
    }

    private OnlineCheckoutRequest request(String email) {
        OnlineCheckoutRequest request = new OnlineCheckoutRequest();
        request.setPayerName("Test User");
        request.setPayerEmail(email);
        request.setPayerPhone("0900000000");
        return request;
    }
}
