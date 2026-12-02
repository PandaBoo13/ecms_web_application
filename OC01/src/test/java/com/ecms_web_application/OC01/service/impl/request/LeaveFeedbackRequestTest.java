package com.ecms_web_application.OC01.service.impl.request;

import com.ecms_web_application.OC01.dto.request.request.RequestCreateRequest;
import com.ecms_web_application.OC01.dto.request.request.RequestReviewRequest;
import com.ecms_web_application.OC01.dto.response.request.RequestDetailResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.AttendanceRecord;
import com.ecms_web_application.OC01.entity.AuditLog;
import com.ecms_web_application.OC01.entity.Enrollment;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.course.Session;
import com.ecms_web_application.OC01.entity.enums.AttendanceStatus;
import com.ecms_web_application.OC01.entity.enums.CourseStatus;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.entity.enums.RequestStatus;
import com.ecms_web_application.OC01.entity.enums.RequestType;
import com.ecms_web_application.OC01.entity.enums.SessionStatus;
import com.ecms_web_application.OC01.entity.request.Request;
import com.ecms_web_application.OC01.event.RequestReviewedEvent;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.generic.mapper.RequestMapper;
import com.ecms_web_application.OC01.generic.validator.RequestValidator;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.SessionRepository;
import com.ecms_web_application.OC01.repository.AttendanceRecordRepository;
import com.ecms_web_application.OC01.repository.AuditLogRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.CourseConflictService;
import com.ecms_web_application.OC01.service.handler.GenericHandler;
import com.ecms_web_application.OC01.service.handler.LeaveFeedbackHandler;
import com.ecms_web_application.OC01.service.handler.RequestHandlerRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveFeedbackRequestTest {

    private static final Long COURSE_ID = 10L;
    private static final Long SESSION_ID = 20L;
    private static final Long REQUEST_ID = 77L;
    private static final Long STUDENT_ACCOUNT_ID = 5L;
    private static final Long STUDENT_ID = 60L;
    private static final Long ENROLLMENT_ID = 50L;
    private static final Long TEACHER_ID = 99L;

    @Mock RequestRepository requestRepository;
    @Mock AccountRepository accountRepository;
    @Mock CourseRepository courseRepository;
    @Mock SessionRepository sessionRepository;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock CourseConflictService courseConflictService;
    @Mock AttendanceRecordRepository attendanceRecordRepository;
    @Mock AuditLogRepository auditLogRepository;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock StudentRepository studentRepository;

    private RequestServiceImpl service;
    private Course course;
    private Session session;
    private Enrollment enrollment;
    private Student student;
    private Account teacher;
    private Account learner;

    @BeforeEach
    void setUp() {
        teacher = account(TEACHER_ID, "INSTRUCTOR");
        learner = account(STUDENT_ACCOUNT_ID, "STUDENT");

        course = new Course();
        course.setId(COURSE_ID);
        course.setCode("CRS-LEAVE");
        course.setTitle("Khóa xin nghỉ");
        course.setCourseType(CourseType.OFFLINE);
        course.setStatus(CourseStatus.ONGOING);
        course.setTeacher(teacher);

        session = new Session();
        session.setId(SESSION_ID);
        session.setCourse(course);
        session.setTeacher(teacher);
        session.setSessionNumber(1);
        session.setTitle("Buổi 1");
        session.setStatus(SessionStatus.SCHEDULED);
        session.setStartTime(LocalDateTime.now().plusHours(1));
        session.setEndTime(LocalDateTime.now().plusHours(3));
        session.setSessionDate(session.getStartTime().toLocalDate());

        enrollment = new Enrollment();
        enrollment.setId(ENROLLMENT_ID);
        enrollment.setCourseId(COURSE_ID);
        enrollment.setStudentId(STUDENT_ID);
        enrollment.setStatus(EnrollmentStatus.ACTIVE);
        enrollment.setEnrolledAt(LocalDateTime.now().minusDays(7));

        student = new Student();
        student.setId(STUDENT_ID);
        student.setUserId(STUDENT_ACCOUNT_ID);
        student.setStudentCode("SV-DEMO");
        student.setFullName("Học viên demo");

        LeaveFeedbackHandler handler = new LeaveFeedbackHandler(
                attendanceRecordRepository, auditLogRepository, sessionRepository,
                enrollmentRepository, studentRepository, requestRepository);
        RequestHandlerRegistry registry = new RequestHandlerRegistry(
                List.of(handler), new GenericHandler());
        service = new RequestServiceImpl(
                requestRepository, accountRepository, courseRepository, sessionRepository,
                new RequestValidator(), new RequestMapper(), registry, eventPublisher, courseConflictService);

        login("STUDENT", STUDENT_ACCOUNT_ID);
        stubCommon();
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void studentCreatesLeaveRequestAsPending() {
        RequestDetailResponse response = service.create(createRequest(leavePayload()));

        ArgumentCaptor<Request> captor = ArgumentCaptor.forClass(Request.class);
        verify(requestRepository).save(captor.capture());
        Request saved = captor.getValue();
        assertEquals(RequestType.LEAVE_FEEDBACK, saved.getRequestType());
        assertEquals(RequestStatus.PENDING, saved.getStatus());
        assertEquals("SESSION", saved.getTargetEntityType());
        assertEquals(SESSION_ID, saved.getTargetEntityId());
        assertEquals(STUDENT_ACCOUNT_ID, saved.getRequesterId());
        assertEquals(ENROLLMENT_ID, ((Number) saved.getPayload().get("enrollmentId")).longValue());
        assertTrue(saved.getRequestCode().startsWith("REQ-"));
        assertEquals("PENDING", response.getStatus());
        verify(attendanceRecordRepository, never()).save(any(AttendanceRecord.class));
    }

    @Test
    void duplicatePendingLeaveForSameEnrollmentAndSessionIsRejected() {
        when(requestRepository.findAllByRequestTypeAndTargetEntityTypeAndTargetEntityIdAndStatus(
                RequestType.LEAVE_FEEDBACK, "SESSION", SESSION_ID, RequestStatus.PENDING))
                .thenReturn(List.of(pendingLeave()));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.create(createRequest(leavePayload())));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Đã có đơn xin nghỉ đang chờ duyệt cho buổi học này", error.getMessage());
        verify(requestRepository, never()).save(any(Request.class));
    }

    @Test
    void studentCannotCreateLeaveForAnotherEnrollment() {
        Student anotherStudent = new Student();
        anotherStudent.setId(999L);
        anotherStudent.setUserId(STUDENT_ACCOUNT_ID);
        when(studentRepository.findByUserId(STUDENT_ACCOUNT_ID)).thenReturn(Optional.of(anotherStudent));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.create(createRequest(leavePayload())));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertEquals("Bạn chỉ có thể tạo đơn xin nghỉ cho chính mình", error.getMessage());
        verify(requestRepository, never()).save(any(Request.class));
    }

    @Test
    void assignedInstructorApprovesLeaveAndMarksExcused() {
        login("INSTRUCTOR", TEACHER_ID);
        Request pending = pendingLeave();
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(pending));
        when(accountRepository.findByIdWithRoleAndProfile(TEACHER_ID)).thenReturn(Optional.of(teacher));

        RequestReviewRequest review = new RequestReviewRequest();
        review.setApproved(true);
        review.setNote("Đồng ý");
        RequestDetailResponse response = service.review(REQUEST_ID, review);

        assertEquals("APPROVED", response.getStatus());
        assertEquals(RequestStatus.APPROVED, pending.getStatus());
        assertEquals(TEACHER_ID, pending.getResolvedBy());
        assertNotNull(pending.getResolvedAt());

        ArgumentCaptor<AttendanceRecord> recordCaptor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(attendanceRecordRepository).save(recordCaptor.capture());
        AttendanceRecord record = recordCaptor.getValue();
        assertEquals(ENROLLMENT_ID, record.getEnrollmentId());
        assertEquals(SESSION_ID, record.getSessionId());
        assertEquals(AttendanceStatus.EXCUSED, record.getStatus());
        assertEquals("Đi du lịch", record.getNote());
        assertEquals(TEACHER_ID, record.getMarkedBy());

        assertEquals("NOT_MARKED", pending.getResponseData().get("attendancePreviousStatus"));
        assertEquals(Boolean.TRUE, pending.getResponseData().get("attendanceRecordCreated"));
        verify(auditLogRepository).save(argThat(log -> "SESSION_ATTENDANCE".equals(log.getEntityType())
                && "CREATE".equals(log.getAction())
                && "NOT_MARKED".equals(log.getOldValue().get("status"))
                && "EXCUSED".equals(log.getNewValue().get("status"))));
        verify(eventPublisher).publishEvent(new RequestReviewedEvent(REQUEST_ID, true));
    }

    @Test
    void reviewSetsResolvedFieldsBeforeHandlerQueryToAvoidAutoFlushConstraintViolation() {
        login("INSTRUCTOR", TEACHER_ID);
        Request pending = pendingLeave();
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(pending));
        when(accountRepository.findByIdWithRoleAndProfile(TEACHER_ID)).thenReturn(Optional.of(teacher));

        // Handler chạy query → Hibernate sẽ auto-flush tại đây trong transaction thật.
        when(attendanceRecordRepository.findByEnrollmentIdAndSessionIdForUpdate(ENROLLMENT_ID, SESSION_ID))
                .thenAnswer(inv -> {
                    assertNotNull(pending.getResolvedAt(),
                            "resolvedAt phải được set trước khi handler chạy query");
                    assertEquals(TEACHER_ID, pending.getResolvedBy());
                    assertEquals(RequestStatus.APPROVED, pending.getStatus());
                    return Optional.empty();
                });

        RequestReviewRequest review = new RequestReviewRequest();
        review.setApproved(true);
        service.review(REQUEST_ID, review);

        assertNotNull(pending.getResolvedAt());
        assertEquals(TEACHER_ID, pending.getResolvedBy());
    }

    @Test
    void approvalIsRejectedWhenStudentAlreadyMarkedPresent() {
        login("INSTRUCTOR", TEACHER_ID);
        Request pending = pendingLeave();
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(pending));
        when(accountRepository.findByIdWithRoleAndProfile(TEACHER_ID)).thenReturn(Optional.of(teacher));
        AttendanceRecord present = new AttendanceRecord();
        present.setEnrollmentId(ENROLLMENT_ID);
        present.setSessionId(SESSION_ID);
        present.setStatus(AttendanceStatus.PRESENT);
        when(attendanceRecordRepository.findByEnrollmentIdAndSessionIdForUpdate(ENROLLMENT_ID, SESSION_ID))
                .thenReturn(Optional.of(present));

        RequestReviewRequest review = new RequestReviewRequest();
        review.setApproved(true);
        ErrorHandler error = assertThrows(ErrorHandler.class, () -> service.review(REQUEST_ID, review));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertTrue(error.getMessage().contains("đã được điểm danh CÓ MẶT"));
        verify(attendanceRecordRepository, never()).save(any(AttendanceRecord.class));
        verify(auditLogRepository, never()).save(any(AuditLog.class));
    }

    @Test
    void rejectingLeaveAfterSessionHappenedMarksAbsent() {
        login("INSTRUCTOR", TEACHER_ID);
        session.setStartTime(LocalDateTime.now().minusHours(2));
        session.setEndTime(LocalDateTime.now().minusHours(1));
        Request pending = pendingLeave();
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(pending));
        when(accountRepository.findByIdWithRoleAndProfile(TEACHER_ID)).thenReturn(Optional.of(teacher));
        AttendanceRecord existing = new AttendanceRecord();
        existing.setEnrollmentId(ENROLLMENT_ID);
        existing.setSessionId(SESSION_ID);
        existing.setStatus(AttendanceStatus.NOT_MARKED);
        when(attendanceRecordRepository.findByEnrollmentIdAndSessionIdForUpdate(ENROLLMENT_ID, SESSION_ID))
                .thenReturn(Optional.of(existing));

        RequestReviewRequest review = new RequestReviewRequest();
        review.setApproved(false);
        review.setNote("Không đồng ý");
        RequestDetailResponse response = service.review(REQUEST_ID, review);

        assertEquals("REJECTED", response.getStatus());
        assertEquals("Không đồng ý", pending.getRejectReason());
        assertEquals(AttendanceStatus.ABSENT, existing.getStatus());
        assertEquals("Từ chối đơn nghỉ: Không đồng ý", existing.getNote());
        verify(attendanceRecordRepository).save(existing);
    }

    @Test
    void revokingApprovedLeaveRestoresPreviousAttendance() {
        login("INSTRUCTOR", TEACHER_ID);
        Request approved = pendingLeave();
        approved.setStatus(RequestStatus.APPROVED);
        approved.setResolvedBy(TEACHER_ID);
        approved.setResponseData(Map.of(
                "attendancePreviousStatus", "NOT_MARKED",
                "attendanceRecordCreated", false));
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(approved));
        when(accountRepository.findByIdWithRoleAndProfile(TEACHER_ID)).thenReturn(Optional.of(teacher));
        AttendanceRecord excused = new AttendanceRecord();
        excused.setEnrollmentId(ENROLLMENT_ID);
        excused.setSessionId(SESSION_ID);
        excused.setStatus(AttendanceStatus.EXCUSED);
        excused.setNote("Đi du lịch");
        when(attendanceRecordRepository.findByEnrollmentIdAndSessionIdForUpdate(ENROLLMENT_ID, SESSION_ID))
                .thenReturn(Optional.of(excused));

        service.revoke(REQUEST_ID);

        assertEquals(RequestStatus.CANCELLED, approved.getStatus());
        assertEquals(AttendanceStatus.NOT_MARKED, excused.getStatus());
        assertNull(excused.getNote());
        assertEquals(TEACHER_ID, approved.getResponseData().get("revokedBy"));
        verify(attendanceRecordRepository).save(excused);
        verify(auditLogRepository).save(argThat(log -> "UPDATE".equals(log.getAction())
                && "EXCUSED".equals(log.getOldValue().get("status"))
                && "NOT_MARKED".equals(log.getNewValue().get("status"))));
    }

    private void stubCommon() {
        lenient().when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        lenient().when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        lenient().when(enrollmentRepository.findById(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        lenient().when(studentRepository.findByUserId(STUDENT_ACCOUNT_ID)).thenReturn(Optional.of(student));
        lenient().when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        lenient().when(requestRepository.countByCreatedAtBetween(any(), any())).thenReturn(0L);
        lenient().when(requestRepository.findByRequestCode(anyString())).thenReturn(Optional.empty());
        lenient().when(requestRepository.save(any(Request.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(accountRepository.findAllById(anySet())).thenReturn(List.of(teacher, learner));
        lenient().when(requestRepository.findLatestByTargetAndType(
                        eq("COURSE"), eq(COURSE_ID), eq(RequestType.COURSE_GRADE_APPROVAL)))
                .thenReturn(Optional.empty());
        lenient().when(requestRepository.findAllByRequestTypeAndTargetEntityTypeAndTargetEntityIdAndStatus(
                        eq(RequestType.LEAVE_FEEDBACK), eq("SESSION"), eq(SESSION_ID), eq(RequestStatus.PENDING)))
                .thenReturn(List.of());
        lenient().when(attendanceRecordRepository.findByEnrollmentIdAndSessionIdForUpdate(any(), any()))
                .thenReturn(Optional.empty());
        lenient().when(attendanceRecordRepository.save(any(AttendanceRecord.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private RequestCreateRequest createRequest(Map<String, Object> payload) {
        RequestCreateRequest request = new RequestCreateRequest();
        request.setRequestType(RequestType.LEAVE_FEEDBACK.getCode());
        request.setTitle("Xin nghỉ buổi học");
        request.setDescription("Đi du lịch");
        request.setTargetEntityId(SESSION_ID);
        request.setPayload(payload);
        return request;
    }

    private Map<String, Object> leavePayload() {
        return new HashMap<>(Map.of("enrollmentId", ENROLLMENT_ID, "reason", "Đi du lịch"));
    }

    private Request pendingLeave() {
        Request request = new Request();
        request.setId(REQUEST_ID);
        request.setRequestCode("REQ-TEST-0001");
        request.setRequestType(RequestType.LEAVE_FEEDBACK);
        request.setRequesterId(STUDENT_ACCOUNT_ID);
        request.setTargetEntityType("SESSION");
        request.setTargetEntityId(SESSION_ID);
        request.setTitle("Xin nghỉ buổi học");
        request.setDescription("Đi du lịch");
        request.setPayload(leavePayload());
        request.setStatus(RequestStatus.PENDING);
        return request;
    }

    private void login(String roleCode, Long accountId) {
        Account current = account(accountId, roleCode);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(current, null, List.of()));
    }

    private Account account(Long id, String roleCode) {
        Account account = new Account();
        account.setId(id);
        Role role = new Role();
        role.setCode(roleCode);
        account.setRole(role);
        return account;
    }
}
