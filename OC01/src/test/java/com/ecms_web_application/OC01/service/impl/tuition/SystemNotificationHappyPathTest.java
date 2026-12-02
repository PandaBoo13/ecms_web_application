package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.dto.request.NotificationRequest;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.entity.enums.PaymentMethod;
import com.ecms_web_application.OC01.entity.enums.RequestType;
import com.ecms_web_application.OC01.entity.request.Request;
import com.ecms_web_application.OC01.event.InvoiceCancelledEvent;
import com.ecms_web_application.OC01.event.InvoiceExtendedEvent;
import com.ecms_web_application.OC01.event.InvoicePaidEvent;
import com.ecms_web_application.OC01.event.InvoiceRefundedEvent;
import com.ecms_web_application.OC01.event.RefundApprovalRequestedEvent;
import com.ecms_web_application.OC01.event.RequestReviewedEvent;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.SessionRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.EnrollmentService;
import com.ecms_web_application.OC01.service.NotificationService;
import com.ecms_web_application.OC01.service.impl.enrollment.OnlineEnrollmentOnPaymentListener;
import com.ecms_web_application.OC01.service.impl.request.RequestReviewedNotificationListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SystemNotificationHappyPathTest {
    private static final Long INVOICE_ID = 5L;
    private static final Long STUDENT_ID = 2L;
    private static final Long STUDENT_ACCOUNT_ID = 7462L;
    private static final Long ACCOUNTANT_ID = 15048L;
    private static final Long ADMIN_ID = 90001L;

    @Mock InvoiceRepository invoiceRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock AccountRepository accountRepository;
    @Mock RequestRepository requestRepository;
    @Mock SessionRepository sessionRepository;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock LeadRepository leadRepository;
    @Mock EnrollmentService enrollmentService;
    @Mock NotificationService notificationService;
    @Mock TuitionPaymentLinkService paymentLinkService;

    private Student student;
    private Course course;
    private Account accountant;
    private Account admin;

    @BeforeEach
    void setUp() {
        student = new Student();
        student.setId(STUDENT_ID);
        student.setUserId(STUDENT_ACCOUNT_ID);

        course = new Course();
        course.setId(7L);
        course.setTitle("Khóa OFFLINE");

        accountant = new Account();
        accountant.setId(ACCOUNTANT_ID);
        accountant.setIsActive(true);
        accountant.setDeletedAt(null);

        admin = new Account();
        admin.setId(ADMIN_ID);
        admin.setIsActive(true);
        admin.setDeletedAt(null);
    }

    /** 1. Gia hạn hóa đơn quá hạn → học viên cũ nhận chuông kèm hạn mới. */
    @Test
    void extendedInvoice_notifiesExistingStudentWithNewDueDate() {
        Invoice invoice = tuitionInvoice(InvoiceStatus.PENDING, PaymentMethod.BANK_TRANSFER);
        invoice.setStudentId(STUDENT_ID);
        invoice.setDueAt(LocalDateTime.of(2026, 11, 30, 17, 30));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(paymentLinkService.createPaymentRedirectUrl(INVOICE_ID)).thenReturn("https://pay.test/link");

        new InvoiceExtendedNotificationListener(
                invoiceRepository, studentRepository, paymentLinkService, notificationService)
                .notifyStudent(new InvoiceExtendedEvent(INVOICE_ID));

        NotificationRequest sent = captured();
        assertEquals("Hóa đơn đã được gia hạn thành công. Vui lòng thanh toán sớm", sent.getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("hạn mới 17:30 30/11/2026"), sent.getContent());
        assertEquals("https://pay.test/link", sent.getExtraData().get("url"));
    }

    /** 2. Hủy hóa đơn → học viên nhận chuông kèm lý do. */
    @Test
    void cancelledInvoice_notifiesStudentWithReason() {
        Invoice invoice = tuitionInvoice(InvoiceStatus.CANCELLED, PaymentMethod.BANK_TRANSFER);
        invoice.setStudentId(STUDENT_ID);
        invoice.setReason("Học viên chuyển trường");
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(courseRepository.findById(7L)).thenReturn(Optional.of(course));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));

        new InvoiceCancelledNotificationListener(
                invoiceRepository, courseRepository, studentRepository, notificationService)
                .notifyStudent(new InvoiceCancelledEvent(INVOICE_ID));

        NotificationRequest sent = captured();
        assertEquals("Hóa đơn đã hủy", sent.getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("Học viên chuyển trường"), sent.getContent());
        assertEquals("Học viên chuyển trường", sent.getExtraData().get("reason"));
    }

    /** 3. Thanh toán chuyển khoản thành công → kế toán nhận chuông. */
    @Test
    void bankTransferPaid_notifiesAccountant() {
        Invoice invoice = tuitionInvoice(InvoiceStatus.PAID, PaymentMethod.BANK_TRANSFER);
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));
        when(courseRepository.findById(7L)).thenReturn(Optional.of(course));
        when(accountRepository.findByRoleCode("ACCOUNTANT")).thenReturn(List.of(accountant));

        new OnlineEnrollmentOnPaymentListener(
                invoiceRepository, courseRepository, studentRepository, accountRepository,
                leadRepository, enrollmentService, notificationService)
                .notifyWhenPaid(new InvoicePaidEvent(INVOICE_ID));

        NotificationRequest sent = captured();
        assertEquals("Hóa đơn chuyển khoản đã được thanh toán", sent.getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.getReceiverAccountIds());
        assertEquals("/admin/tuition", sent.getExtraData().get("url"));
    }

    /** 4. Kế toán gửi yêu cầu hoàn tiền → Admin nhận chuông. */
    @Test
    void refundApprovalRequested_notifiesAdmins() {
        Request request = refundRequest(99L, RequestStatusStub.PENDING, null);
        when(requestRepository.findById(99L)).thenReturn(Optional.of(request));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(tuitionInvoice(InvoiceStatus.PAID, PaymentMethod.BANK_TRANSFER)));
        when(accountRepository.findByRoleCode("ADMIN")).thenReturn(List.of(admin));

        new RefundApprovalRequestedNotificationListener(
                requestRepository, invoiceRepository, accountRepository, notificationService)
                .notifyAdmins(new RefundApprovalRequestedEvent(99L, INVOICE_ID, ACCOUNTANT_ID));

        NotificationRequest sent = captured();
        assertEquals("Yêu cầu phê duyệt hoàn tiền mới", sent.getTitle());
        assertEquals(List.of(ADMIN_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("1,500,000 đ"), sent.getContent());
        assertTrue(sent.getContent().contains("Học viên muốn hoàn"), sent.getContent());
        assertEquals("/admin/requests?requestId=99", sent.getExtraData().get("url"));
    }

    /** 5a. Admin phê duyệt → kế toán (người gửi) nhận chuông. */
    @Test
    void refundApproved_notifiesRequesterAccountant() {
        Request request = refundRequest(99L, RequestStatusStub.APPROVED, null);
        when(requestRepository.findById(99L)).thenReturn(Optional.of(request));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(tuitionInvoice(InvoiceStatus.PAID, PaymentMethod.BANK_TRANSFER)));

        new RequestReviewedNotificationListener(requestRepository, invoiceRepository, sessionRepository,
                courseRepository, enrollmentRepository, studentRepository, notificationService)
                .notifyRequester(new RequestReviewedEvent(99L, true));

        NotificationRequest sent = captured();
        assertEquals("Yêu cầu hoàn tiền đã được phê duyệt", sent.getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("được phê duyệt"), sent.getContent());
        assertEquals("/admin/refunds?requestId=99", sent.getExtraData().get("url"));
    }

    /** 5b. Admin từ chối → kế toán nhận chuông kèm lý do. */
    @Test
    void refundRejected_notifiesRequesterAccountantWithReason() {
        Request request = refundRequest(99L, RequestStatusStub.REJECTED, "Sai thông tin hóa đơn");
        when(requestRepository.findById(99L)).thenReturn(Optional.of(request));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(tuitionInvoice(InvoiceStatus.PAID, PaymentMethod.BANK_TRANSFER)));

        new RequestReviewedNotificationListener(requestRepository, invoiceRepository, sessionRepository,
                courseRepository, enrollmentRepository, studentRepository, notificationService)
                .notifyRequester(new RequestReviewedEvent(99L, false));

        NotificationRequest sent = captured();
        assertEquals("Yêu cầu hoàn tiền đã bị từ chối", sent.getTitle());
        assertEquals(List.of(ACCOUNTANT_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("Sai thông tin hóa đơn"), sent.getContent());
    }

    /** 6. Kế toán ghi nhận hoàn tiền → học viên nhận chuông hoàn tiền thành công. */
    @Test
    void refundRecorded_notifiesStudent() {
        Invoice refund = new Invoice();
        refund.setId(3553L);
        refund.setInvoiceCode("INV-REFUND-1");
        refund.setType(InvoiceType.REFUND);
        refund.setStatus(InvoiceStatus.PAID);
        refund.setStudentId(STUDENT_ID);
        refund.setOriginalInvoiceId(INVOICE_ID);
        refund.setAmount(new BigDecimal("1500000"));
        refund.setReason("Học viên muốn hoàn");
        refund.setConfirmedBy(ACCOUNTANT_ID);

        Invoice original = tuitionInvoice(InvoiceStatus.PAID, PaymentMethod.BANK_TRANSFER);
        when(invoiceRepository.findById(3553L)).thenReturn(Optional.of(refund));
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(original));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));

        new RefundRecordedNotificationListener(invoiceRepository, studentRepository, notificationService)
                .notifyStudent(new InvoiceRefundedEvent(3553L));

        NotificationRequest sent = captured();
        assertEquals("Hoàn tiền thành công", sent.getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("Học viên muốn hoàn"), sent.getContent());
        assertEquals(INVOICE_ID, sent.getReferenceId());
        assertEquals("/student/tuition", sent.getExtraData().get("url"));
    }

    private Invoice tuitionInvoice(InvoiceStatus status, PaymentMethod method) {
        Invoice invoice = new Invoice();
        invoice.setId(INVOICE_ID);
        invoice.setInvoiceCode("INV-TEST");
        invoice.setType(InvoiceType.TUITION_PAYMENT);
        invoice.setStatus(status);
        invoice.setPaymentMethod(method);
        invoice.setCourseId(7L);
        invoice.setAmount(new BigDecimal("1500000"));
        invoice.setConfirmedBy(ACCOUNTANT_ID);
        return invoice;
    }

    private Request refundRequest(Long id, RequestStatusStub status, String rejectReason) {
        Request request = new Request();
        request.setId(id);
        request.setRequestCode("REQ-REFUND-TEST");
        request.setRequestType(RequestType.INVOICE_REFUND);
        request.setTargetEntityId(INVOICE_ID);
        request.setRequesterId(ACCOUNTANT_ID);
        request.setDescription("Học viên muốn hoàn");
        request.setPayload(Map.of(
                "amount", new BigDecimal("1500000"),
                "reason", "Học viên muốn hoàn"));
        request.setRejectReason(rejectReason);
        return request;
    }

    private NotificationRequest captured() {
        ArgumentCaptor<NotificationRequest> captor = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationService, atLeastOnce()).sendNotification(captor.capture());
        assertEquals(1, captor.getAllValues().size(), "Mỗi kịch bản chỉ được phát đúng 1 chuông");
        return captor.getValue();
    }

    /** Chỉ dùng để tránh import enum RequestStatus vào test helper. */
    private enum RequestStatusStub { PENDING, APPROVED, REJECTED }
}
