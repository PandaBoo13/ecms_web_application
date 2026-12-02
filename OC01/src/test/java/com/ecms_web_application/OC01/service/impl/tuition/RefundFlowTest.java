package com.ecms_web_application.OC01.service.impl.tuition;

import com.ecms_web_application.OC01.config.SecurityUtils;
import com.ecms_web_application.OC01.dto.request.request.RequestCreateRequest;
import com.ecms_web_application.OC01.dto.request.request.RequestReviewRequest;
import com.ecms_web_application.OC01.dto.request.tuition.RefundInvoiceRequest;
import com.ecms_web_application.OC01.dto.request.tuition.SubmitRefundApprovalRequest;
import com.ecms_web_application.OC01.dto.response.request.RequestDetailResponse;
import com.ecms_web_application.OC01.dto.response.tuition.InvoiceResponse;
import com.ecms_web_application.OC01.dto.response.tuition.RefundApprovalStatusResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.entity.enums.PaymentMethod;
import com.ecms_web_application.OC01.entity.enums.RequestStatus;
import com.ecms_web_application.OC01.entity.enums.RequestType;
import com.ecms_web_application.OC01.entity.request.Request;
import com.ecms_web_application.OC01.event.InvoiceRefundedEvent;
import com.ecms_web_application.OC01.event.RequestReviewedEvent;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.generic.mapper.RequestMapper;
import com.ecms_web_application.OC01.generic.validator.RequestValidator;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.PaymentWebhookLogRepository;
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.SessionRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.AuditLogService;
import com.ecms_web_application.OC01.service.CourseConflictService;
import com.ecms_web_application.OC01.service.EnrollmentService;
import com.ecms_web_application.OC01.service.NotificationService;
import com.ecms_web_application.OC01.service.TuitionService;
import com.ecms_web_application.OC01.service.handler.GenericHandler;
import com.ecms_web_application.OC01.service.handler.InvoiceRefundHandler;
import com.ecms_web_application.OC01.service.handler.RequestHandlerRegistry;
import com.ecms_web_application.OC01.service.impl.request.RequestServiceImpl;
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
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundFlowTest {

    private static final Long INVOICE_ID = 71L;
    private static final Long REFUND_ID = 72L;
    private static final Long COURSE_ID = 34L;
    private static final Long STUDENT_ID = 5L;
    private static final Long REQUEST_ID = 88L;
    private static final Long ADMIN_ID = 1L;
    private static final Long REQUESTER_ID = 91L;
    private static final BigDecimal PAID_AMOUNT = new BigDecimal("1500000");
    private static final BigDecimal REFUND_AMOUNT = new BigDecimal("500000");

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
    @Mock TuitionService handlerTuitionService;
    @Mock SessionRepository sessionRepository;
    @Mock CourseConflictService courseConflictService;

    @InjectMocks TuitionServiceImpl tuitionService;

    private RequestServiceImpl reviewService;
    private Invoice original;
    private Course course;
    private Request pending;

    @BeforeEach
    void setUp() {
        login("ADMIN", ADMIN_ID);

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

        pending = new Request();
        pending.setId(REQUEST_ID);
        pending.setRequestCode("REQ-REFUND-0001");
        pending.setRequestType(RequestType.INVOICE_REFUND);
        pending.setRequesterId(REQUESTER_ID);
        pending.setTargetEntityType("INVOICE");
        pending.setTargetEntityId(INVOICE_ID);
        pending.setTitle("Yêu cầu duyệt hoàn tiền hóa đơn INV-REFUND-0001");
        pending.setStatus(RequestStatus.PENDING);
        pending.setPayload(refundPayload());
        pending.setCreatedAt(LocalDateTime.now().minusHours(1));

        lenient().when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(original));
        lenient().when(invoiceRepository.findByIdForUpdate(INVOICE_ID)).thenReturn(Optional.of(original));
        lenient().when(invoiceRepository.existsByOriginalInvoiceId(INVOICE_ID)).thenReturn(false);
        lenient().when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        lenient().when(accountRepository.findByIdWithRoleAndProfile(ADMIN_ID))
                .thenReturn(Optional.of(account(ADMIN_ID, "ADMIN")));
        lenient().when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(pending));
        lenient().when(requestRepository.save(any(Request.class))).thenAnswer(inv -> inv.getArgument(0));

        InvoiceRefundHandler handler = new InvoiceRefundHandler(handlerTuitionService);
        RequestHandlerRegistry registry = new RequestHandlerRegistry(List.of(handler), new GenericHandler());
        reviewService = new RequestServiceImpl(
                requestRepository, accountRepository, courseRepository, sessionRepository,
                new RequestValidator(), new RequestMapper(), registry, eventPublisher, courseConflictService);
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    // ════════════════════════════════════════════════════════════
    // 1. GỬI DUYỆT HOÀN TIỀN
    // ════════════════════════════════════════════════════════════

    @Test
    void submitCreatesInvoiceRefundRequestWithPayloadAndAuditLog() {
        RequestDetailResponse created = new RequestDetailResponse();
        created.setStatus("PENDING");
        when(requestService.create(any(RequestCreateRequest.class))).thenReturn(created);

        RequestDetailResponse response = tuitionService.submitRefundApprovalRequest(
                INVOICE_ID, submitRequest(REFUND_AMOUNT, "  Học viên hủy khóa  "));

        ArgumentCaptor<RequestCreateRequest> captor = ArgumentCaptor.forClass(RequestCreateRequest.class);
        verify(requestService).create(captor.capture());
        RequestCreateRequest req = captor.getValue();
        assertEquals("INVOICE_REFUND", req.getRequestType());
        assertEquals("INVOICE", RequestType.INVOICE_REFUND.getTargetEntityType());
        assertEquals(INVOICE_ID, req.getTargetEntityId());
        assertTrue(req.getTitle().contains("INV-REFUND-0001"));
        assertEquals("Học viên hủy khóa", req.getDescription());
        assertEquals(0, ((BigDecimal) req.getPayload().get("amount")).compareTo(REFUND_AMOUNT));
        assertEquals("Học viên hủy khóa", req.getPayload().get("reason"));
        assertEquals(created, response);
        verify(auditLogService).log(eq("REFUND_APPROVAL_REQUEST"), eq("Invoice"), eq(INVOICE_ID),
                contains("500000"));
    }

    @Test
    void submitRequiresFinanceStaff() {
        login("INSTRUCTOR", 3L);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(INVOICE_ID, submitRequest(REFUND_AMOUNT, "Lý do")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verifyNoInteractions(requestService);
    }

    @Test
    void submitBlockedWhenInvoiceNotPaid() {
        original.setStatus(InvoiceStatus.PENDING);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(INVOICE_ID, submitRequest(REFUND_AMOUNT, "Lý do")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Chỉ hoàn tiền cho hóa đơn đã PAID", error.getMessage());
    }

    @Test
    void submitBlockedForOnlineCourse() {
        course.setCourseType(CourseType.ONLINE);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(INVOICE_ID, submitRequest(REFUND_AMOUNT, "Lý do")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("Chỉ hoàn tiền cho hóa đơn khóa OFFLINE", error.getMessage());
    }

    @Test
    void submitBlockedAtOrAfterCourseEnd() {
        course.setEndDate(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(INVOICE_ID, submitRequest(REFUND_AMOUNT, "Lý do")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertTrue(error.getMessage().contains("Không thể hoàn tiền từ ngày kết thúc khóa học"));
    }

    @Test
    void submitBlockedWhenRefundAlreadyExists() {
        when(invoiceRepository.existsByOriginalInvoiceId(INVOICE_ID)).thenReturn(true);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(INVOICE_ID, submitRequest(REFUND_AMOUNT, "Lý do")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Hóa đơn gốc đã có chứng từ hoàn tiền", error.getMessage());
    }

    @Test
    void submitBlockedWhenAmountExceedsPaidAmount() {
        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(
                        INVOICE_ID, submitRequest(new BigDecimal("1600000"), "Lý do")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertTrue(error.getMessage().contains("không vượt số tiền đã thu"));
    }

    @Test
    void submitBlockedWhenReasonIsBlank() {
        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.submitRefundApprovalRequest(INVOICE_ID, submitRequest(REFUND_AMOUNT, "   ")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("Vui lòng nhập lý do hoàn tiền", error.getMessage());
    }

    // ════════════════════════════════════════════════════════════
    // 2. DUYỆT HOÀN TIỀN
    // ════════════════════════════════════════════════════════════

    @Test
    void adminApprovesRefundAndHandlerValidatesWithResolvedFieldsSet() {
        doAnswer(inv -> {
            Long validatedInvoiceId = inv.getArgument(0);
            SubmitRefundApprovalRequest parsed = inv.getArgument(1);
            assertEquals(INVOICE_ID, validatedInvoiceId);
            assertNotNull(pending.getResolvedAt());
            assertEquals(ADMIN_ID, pending.getResolvedBy());
            assertEquals(RequestStatus.APPROVED, pending.getStatus());
            assertEquals(0, parsed.getAmount().compareTo(REFUND_AMOUNT));
            assertEquals("Học viên hủy khóa", parsed.getReason());
            return null;
        }).when(handlerTuitionService).validateRefundApprovalRequest(eq(INVOICE_ID), any());

        RequestDetailResponse response = reviewService.review(REQUEST_ID, approve("Duyệt hoàn tiền"));

        assertEquals("APPROVED", response.getStatus());
        assertEquals(RequestStatus.APPROVED, pending.getStatus());
        assertEquals(ADMIN_ID, pending.getResolvedBy());
        assertNotNull(pending.getResolvedAt());
        assertEquals("Duyệt hoàn tiền", pending.getResponseData().get("note"));
        verify(requestRepository).save(pending);
        verify(eventPublisher).publishEvent(new RequestReviewedEvent(REQUEST_ID, true));
    }

    @Test
    void approvalBlockedWhenHandlerValidationFails() {
        doThrow(new ErrorHandler(HttpStatus.CONFLICT, "Không còn hợp lệ để hoàn tiền"))
                .when(handlerTuitionService).validateRefundApprovalRequest(eq(INVOICE_ID), any());

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> reviewService.review(REQUEST_ID, approve("Duyệt")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Không còn hợp lệ để hoàn tiền", error.getMessage());
        verify(requestRepository, never()).save(any(Request.class));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void rejectRefundSetsReasonAndPublishesRejectedEvent() {
        RequestDetailResponse response = reviewService.review(REQUEST_ID, reject("Sai số tiền"));

        assertEquals("REJECTED", response.getStatus());
        assertEquals(RequestStatus.REJECTED, pending.getStatus());
        assertEquals("Sai số tiền", pending.getRejectReason());
        assertEquals(ADMIN_ID, pending.getResolvedBy());
        assertNotNull(pending.getResolvedAt());
        verifyNoInteractions(handlerTuitionService);
        verify(eventPublisher).publishEvent(new RequestReviewedEvent(REQUEST_ID, false));
    }

    @Test
    void nonAdminCannotApproveRefundRequest() {
        Long accountantId = 2L;
        login("ACCOUNTANT", accountantId);
        when(accountRepository.findByIdWithRoleAndProfile(accountantId))
                .thenReturn(Optional.of(account(accountantId, "ACCOUNTANT")));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> reviewService.review(REQUEST_ID, approve("Duyệt")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verifyNoInteractions(handlerTuitionService);
    }

    // ════════════════════════════════════════════════════════════
    // 3. GHI NHẬN HOÀN TIỀN
    // ════════════════════════════════════════════════════════════

    @Test
    void recordCreatesRefundInvoiceAndTerminatesEnrollmentForFullRefund() {
        allowRefundRecording(PAID_AMOUNT);
        RefundInvoiceRequest request = refundRequest(PAID_AMOUNT);

        InvoiceResponse response = tuitionService.recordApprovedRefund(INVOICE_ID, request);

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());
        Invoice refund = captor.getValue();
        assertEquals(InvoiceType.REFUND, refund.getType());
        assertEquals(INVOICE_ID, refund.getOriginalInvoiceId());
        assertEquals(STUDENT_ID, refund.getStudentId());
        assertEquals(COURSE_ID, refund.getCourseId());
        assertEquals(0, refund.getAmount().compareTo(PAID_AMOUNT));
        assertEquals(InvoiceStatus.PAID, refund.getStatus());
        assertEquals(PaymentMethod.BANK_TRANSFER, refund.getPaymentMethod());
        assertEquals("/proofs/refund.png", refund.getPaymentProofUrl());
        assertEquals("Người nhận", refund.getPayerName());
        assertEquals(ADMIN_ID, refund.getConfirmedBy());
        assertNotNull(refund.getInvoiceCode());
        assertEquals(InvoiceType.REFUND, response.type());
        assertEquals(INVOICE_ID, response.originalInvoiceId());
        verify(enrollmentService).terminateForRefund(
                eq(INVOICE_ID), eq(ADMIN_ID), contains("Hoàn tiền toàn phần"));
        verify(eventPublisher).publishEvent(new InvoiceRefundedEvent(REFUND_ID));
        verify(auditLogService).log(eq("REFUND_RECORDED"), eq("Invoice"), eq(INVOICE_ID),
                contains("REQ-REFUND-0001"));
    }

    @Test
    void recordBlockedWhenAmountDiffersFromApprovedAmount() {
        when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.of(approvedRequest()));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.recordApprovedRefund(INVOICE_ID, refundRequest(new BigDecimal("400000"))));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertTrue(error.getMessage().contains("500000"));
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void recordBlockedWhenProofMissing() {
        when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.of(approvedRequest()));
        RefundInvoiceRequest request = refundRequest(REFUND_AMOUNT);
        request.setProofUrl("  ");

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.recordApprovedRefund(INVOICE_ID, request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("Vui lòng tải ảnh minh chứng hoàn tiền", error.getMessage());
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void recordBlockedWhenRefundDateInFuture() {
        when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.of(approvedRequest()));
        RefundInvoiceRequest request = refundRequest(REFUND_AMOUNT);
        request.setRefundedAt(LocalDateTime.now().plusDays(1));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.recordApprovedRefund(INVOICE_ID, request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("Ngày hoàn tiền không được ở tương lai", error.getMessage());
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void recordBlockedWithoutApprovedRequest() {
        when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.empty());

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.recordApprovedRefund(INVOICE_ID, refundRequest(REFUND_AMOUNT)));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Hóa đơn chưa có yêu cầu hoàn tiền được phê duyệt", error.getMessage());
    }

    @Test
    void recordBlockedWhenRefundAlreadyRecorded() {
        when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.of(approvedRequest()));
        when(invoiceRepository.existsByOriginalInvoiceId(INVOICE_ID)).thenReturn(true);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> tuitionService.recordApprovedRefund(INVOICE_ID, refundRequest(REFUND_AMOUNT)));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Hóa đơn gốc đã có chứng từ hoàn tiền", error.getMessage());
        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void approvalStatusAllowsRecordingOnlyWhenApprovedAndNoRefundExists() {
        when(requestRepository.findLatestByTargetAndType(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND)).thenReturn(Optional.of(pending));

        RefundApprovalStatusResponse pendingStatus = tuitionService.getRefundApprovalStatus(INVOICE_ID);
        assertEquals("PENDING_APPROVAL", pendingStatus.status());
        assertFalse(pendingStatus.canRecordRefund());
        assertEquals(0, pendingStatus.requestedAmount().compareTo(REFUND_AMOUNT));

        pending.setStatus(RequestStatus.APPROVED);
        RefundApprovalStatusResponse approvedStatus = tuitionService.getRefundApprovalStatus(INVOICE_ID);
        assertEquals("APPROVED", approvedStatus.status());
        assertTrue(approvedStatus.canRecordRefund());
    }

    // ════════════════════════════════════════════════════════════
    // HELPERS
    // ════════════════════════════════════════════════════════════

    private void allowRefundRecording(BigDecimal approvedAmount) {
        when(requestRepository.findLatestByTargetAndTypeAndStatus(
                "INVOICE", INVOICE_ID, RequestType.INVOICE_REFUND, RequestStatus.APPROVED))
                .thenReturn(Optional.of(approvedRequest(approvedAmount)));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(inv -> {
            Invoice saved = inv.getArgument(0);
            saved.setId(REFUND_ID);
            return saved;
        });
        when(courseRepository.findAllById(anyCollection())).thenReturn(List.of(course));
        when(invoiceRepository.findAllById(anyCollection())).thenReturn(List.of(original));
    }

    private SubmitRefundApprovalRequest submitRequest(BigDecimal amount, String reason) {
        SubmitRefundApprovalRequest request = new SubmitRefundApprovalRequest();
        request.setAmount(amount);
        request.setReason(reason);
        return request;
    }

    private RequestReviewRequest approve(String note) {
        RequestReviewRequest review = new RequestReviewRequest();
        review.setApproved(true);
        review.setNote(note);
        return review;
    }

    private RequestReviewRequest reject(String note) {
        RequestReviewRequest review = new RequestReviewRequest();
        review.setApproved(false);
        review.setNote(note);
        return review;
    }

    private Request approvedRequest() {
        return approvedRequest(REFUND_AMOUNT);
    }

    private Request approvedRequest(BigDecimal amount) {
        Request approved = new Request();
        approved.setId(REQUEST_ID);
        approved.setRequestCode("REQ-REFUND-0001");
        approved.setRequestType(RequestType.INVOICE_REFUND);
        approved.setRequesterId(REQUESTER_ID);
        approved.setTargetEntityType("INVOICE");
        approved.setTargetEntityId(INVOICE_ID);
        approved.setStatus(RequestStatus.APPROVED);
        approved.setPayload(refundPayload(amount));
        approved.setCreatedAt(LocalDateTime.now().minusHours(1));
        approved.setResolvedAt(LocalDateTime.now().minusMinutes(30));
        approved.setResolvedBy(ADMIN_ID);
        return approved;
    }

    private Map<String, Object> refundPayload() {
        return refundPayload(REFUND_AMOUNT);
    }

    private Map<String, Object> refundPayload(BigDecimal amount) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("amount", amount);
        payload.put("reason", "Học viên hủy khóa");
        return payload;
    }

    private RefundInvoiceRequest refundRequest(BigDecimal amount) {
        RefundInvoiceRequest request = new RefundInvoiceRequest();
        request.setAmount(amount);
        request.setPaymentMethod(PaymentMethod.BANK_TRANSFER);
        request.setTransactionReference("TXN-REFUND-001");
        request.setReason("Học viên hủy khóa");
        request.setProofUrl("/proofs/refund.png");
        request.setPayerName("  Người nhận  ");
        request.setPayerEmail("nhan@example.com");
        request.setPayerPhone("0900000000");
        request.setRefundedAt(LocalDateTime.now().minusHours(1));
        return request;
    }

    private Account account(Long id, String roleCode) {
        Account account = new Account();
        account.setId(id);
        Role role = new Role();
        role.setCode(roleCode);
        account.setRole(role);
        return account;
    }

    private void login(String roleCode, Long accountId) {
        Account current = account(accountId, roleCode);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(current, null, List.of()));
    }
}
