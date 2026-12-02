package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.config.JwtService;
import com.ecms_web_application.OC01.dto.response.tuition.PaymentLinkResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Lead;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.event.TuitionPaymentLinkEmailEvent;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.AuditLogService;
import com.ecms_web_application.OC01.service.EmailService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Kiểm chứng TVV (CONSULTANT) được gửi link thanh toán và email nhận đúng địa chỉ. */
@ExtendWith(MockitoExtension.class)
class ConsultantPaymentLinkHappyPathTest {
    @Mock InvoiceRepository invoiceRepository;
    @Mock CourseRepository courseRepository;
    @Mock LeadRepository leadRepository;
    @Mock StudentRepository studentRepository;
    @Mock AccountRepository accountRepository;
    @Mock JwtService jwtService;
    @Mock VnpayGatewayService vnpayGatewayService;
    @Mock AuditLogService auditLogService;
    @Mock EmailService emailService;
    @Mock ApplicationEventPublisher eventPublisher;
    @InjectMocks TuitionPaymentLinkService service;

    private final Invoice invoice = new Invoice();
    private final Course course = new Course();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "apiUrl", "http://api.test");
        Role consultantRole = new Role();
        consultantRole.setCode("CONSULTANT");
        Account consultant = new Account();
        consultant.setId(91L);
        consultant.setRole(consultantRole);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(consultant, "", consultant.getAuthorities()));

        invoice.setId(5L);
        invoice.setInvoiceCode("INV-5");
        invoice.setType(InvoiceType.TUITION_PAYMENT);
        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setCourseId(7L);
        invoice.setAmount(new BigDecimal("1250000"));
        invoice.setDueAt(LocalDateTime.now().plusHours(24));

        course.setId(7L);
        course.setTitle("Khóa OFFLINE");

        when(invoiceRepository.findById(5L)).thenReturn(Optional.of(invoice));
        lenient().when(courseRepository.findById(7L)).thenReturn(Optional.of(course));
        lenient().when(jwtService.generateLinkToken(anyMap(), eq("invoice:5"), anyLong())).thenReturn("token");
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    /** Case 1 mở rộng: khách mới nhận email theo địa chỉ lead. */
    @Test
    void consultantCanQueuePaymentLinkForLeadInvoice() {
        Lead lead = new Lead();
        lead.setId(9L);
        lead.setFullName("Khách hàng mới");
        lead.setEmail("lead@example.com");
        invoice.setLeadId(9L);
        when(leadRepository.findById(9L)).thenReturn(Optional.of(lead));

        PaymentLinkResponse response = service.queuePaymentLinkFromLead(5L, null);

        TuitionPaymentLinkEmailEvent event = capturedEvent();
        assertEquals("lead@example.com", event.recipient());
        assertEquals("INV-5", event.invoiceCode());
        assertTrue(response.emailSent());
        assertTrue(response.paymentLink().contains("token"));
        // SMTP chỉ chạy sau commit → không được gọi trên thread tạo hóa đơn.
        verifyNoInteractions(emailService);
    }

    /** Quản lý tư vấn (CONSULTANT_MANAGER) cũng được xếp email link khi tạo hóa đơn từ lead. */
    @Test
    void consultantManagerCanQueuePaymentLinkForLeadInvoice() {
        Role managerRole = new Role();
        managerRole.setCode("CONSULTANT_MANAGER");
        Account manager = new Account();
        manager.setId(92L);
        manager.setRole(managerRole);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(manager, "", manager.getAuthorities()));

        Lead lead = new Lead();
        lead.setId(9L);
        lead.setFullName("Khách hàng mới");
        lead.setEmail("lead@example.com");
        invoice.setLeadId(9L);
        when(leadRepository.findById(9L)).thenReturn(Optional.of(lead));

        PaymentLinkResponse response = service.queuePaymentLinkFromLead(5L, null);

        TuitionPaymentLinkEmailEvent event = capturedEvent();
        assertEquals("lead@example.com", event.recipient());
        assertEquals("INV-5", event.invoiceCode());
        assertTrue(response.emailSent());
        verifyNoInteractions(emailService);
    }

    /** Case 3 mở rộng: học viên cũ không nhận email link; link được đưa vào notification chuông. */
    @Test
    void rejectsPaymentLinkEmailForExistingStudent() {
        invoice.setLeadId(9L);
        invoice.setStudentId(7L);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.queuePaymentLinkFromLead(5L, null));

        assertEquals(409, error.getStatus().value());
        verifyNoInteractions(emailService);
        verifyNoInteractions(eventPublisher);
    }

    private TuitionPaymentLinkEmailEvent capturedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        return assertInstanceOf(TuitionPaymentLinkEmailEvent.class, captor.getValue());
    }
}
