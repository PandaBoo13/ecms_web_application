package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.dto.request.NotificationRequest;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.entity.enums.PaymentMethod;
import com.ecms_web_application.OC01.event.InvoiceCreatedFromLeadEvent;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvoiceCreatedFromLeadNotificationListenerTest {
    private static final Long INVOICE_ID = 5L;
    private static final Long ACCOUNTANT_ID = 15048L;
    private static final Long STUDENT_ACCOUNT_ID = 7462L;

    @Mock InvoiceRepository invoiceRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock AccountRepository accountRepository;
    @Mock NotificationService notificationService;
    @Mock TuitionPaymentLinkService paymentLinkService;
    @InjectMocks InvoiceCreatedFromLeadNotificationListener listener;

    private Invoice invoice;

    @BeforeEach
    void setUp() {
        invoice = new Invoice();
        invoice.setId(INVOICE_ID);
        invoice.setInvoiceCode("INV-TEST");
        invoice.setType(InvoiceType.TUITION_PAYMENT);
        invoice.setCourseId(7L);
        invoice.setAmount(new BigDecimal("1500000"));
        invoice.setCreatedBy(31L);
        invoice.setDueAt(LocalDateTime.now().plusHours(24));

        Course course = new Course();
        course.setId(7L);
        course.setTitle("Khóa OFFLINE");

        Account accountant = new Account();
        accountant.setId(ACCOUNTANT_ID);
        accountant.setIsActive(true);
        accountant.setDeletedAt(null);

        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(courseRepository.findById(7L)).thenReturn(Optional.of(course));
        when(accountRepository.findByRoleCode("ACCOUNTANT")).thenReturn(List.of(accountant));
    }

    @Test
    void bankTransferForNewCustomer_notifiesOnlyAccountantAsPending() {
        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setPaymentMethod(PaymentMethod.BANK_TRANSFER);

        listener.notifyInvoiceCreated(event(false, null));

        List<NotificationRequest> sent = captured();
        assertEquals(1, sent.size());
        assertEquals("Hóa đơn chuyển khoản mới đang chờ thanh toán", sent.get(0).getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.get(0).getReceiverAccountIds());
        assertEquals("/admin/tuition", sent.get(0).getExtraData().get("url"));
        verifyNoInteractions(paymentLinkService);
    }

    @Test
    void cashForNewCustomer_notifiesOnlyAccountantAsPaid() {
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(PaymentMethod.CASH);

        listener.notifyInvoiceCreated(event(false, null));

        List<NotificationRequest> sent = captured();
        assertEquals(1, sent.size());
        assertEquals("Hóa đơn tiền mặt mới đã thanh toán thành công", sent.get(0).getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.get(0).getReceiverAccountIds());
    }

    /**
     * Hồi quy: luồng ghi danh OFFLINE chạy sau commit có thể đã gán studentId vào hóa đơn tiền mặt
     * của khách hàng mới. Listener phải dựa vào cờ chốt lúc tạo, không đọc lại studentId.
     */
    @Test
    void cashForNewCustomer_whenEnrollmentAttachedStudentLater_stillNotifiesOnlyAccountant() {
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(PaymentMethod.CASH);
        invoice.setStudentId(2L);

        listener.notifyInvoiceCreated(event(false, null));

        List<NotificationRequest> sent = captured();
        assertEquals(1, sent.size());
        assertEquals(List.of(ACCOUNTANT_ID), sent.get(0).getReceiverAccountIds());
        verifyNoInteractions(studentRepository);
    }

    @Test
    void bankTransferForExistingStudent_notifiesAccountantAndStudentWithPaymentUrl() {
        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setPaymentMethod(PaymentMethod.BANK_TRANSFER);
        invoice.setStudentId(2L);
        Student student = new Student();
        student.setId(2L);
        student.setUserId(STUDENT_ACCOUNT_ID);
        when(studentRepository.findById(2L)).thenReturn(Optional.of(student));
        when(paymentLinkService.createPaymentRedirectUrl(INVOICE_ID)).thenReturn("https://pay.test/link");

        listener.notifyInvoiceCreated(event(true, 2L));

        List<NotificationRequest> sent = captured();
        assertEquals(2, sent.size());
        assertEquals("Hóa đơn chuyển khoản mới đang chờ thanh toán", sent.get(0).getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.get(0).getReceiverAccountIds());
        assertEquals("Hóa đơn chuyển khoản mới đang chờ thanh toán", sent.get(1).getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.get(1).getReceiverAccountIds());
        assertEquals("https://pay.test/link", sent.get(1).getExtraData().get("url"));
    }

    @Test
    void cashForExistingStudent_notifiesAccountantAndStudentAsPaid() {
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(PaymentMethod.CASH);
        invoice.setStudentId(2L);
        Student student = new Student();
        student.setId(2L);
        student.setUserId(STUDENT_ACCOUNT_ID);
        when(studentRepository.findById(2L)).thenReturn(Optional.of(student));

        listener.notifyInvoiceCreated(event(true, 2L));

        List<NotificationRequest> sent = captured();
        assertEquals(2, sent.size());
        assertEquals("Hóa đơn tiền mặt mới đã thanh toán thành công", sent.get(0).getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.get(0).getReceiverAccountIds());
        assertEquals("Hóa đơn tiền mặt mới đã thanh toán thành công", sent.get(1).getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.get(1).getReceiverAccountIds());
        verifyNoInteractions(paymentLinkService);
    }

    private InvoiceCreatedFromLeadEvent event(boolean hadStudentAtCreation, Long studentIdAtCreation) {
        return new InvoiceCreatedFromLeadEvent(INVOICE_ID, hadStudentAtCreation, studentIdAtCreation);
    }

    private List<NotificationRequest> captured() {
        ArgumentCaptor<NotificationRequest> captor = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationService, atLeastOnce()).sendNotification(captor.capture());
        return captor.getAllValues();
    }
}
