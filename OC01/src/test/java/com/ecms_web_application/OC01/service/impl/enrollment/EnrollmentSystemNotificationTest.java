package com.ecms_web_application.OC01.service.impl.enrollment;

import com.ecms_web_application.OC01.dto.request.NotificationRequest;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Enrollment;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.course.Session;
import com.ecms_web_application.OC01.entity.enums.AttendanceStatus;
import com.ecms_web_application.OC01.entity.enums.CompletionResult;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.entity.enums.RequestType;
import com.ecms_web_application.OC01.entity.request.Request;
import com.ecms_web_application.OC01.event.EnrollmentCompletedEvent;
import com.ecms_web_application.OC01.event.EnrollmentCreatedEvent;
import com.ecms_web_application.OC01.event.RequestCreatedEvent;
import com.ecms_web_application.OC01.event.RequestReviewedEvent;
import com.ecms_web_application.OC01.event.SessionAttendanceSavedEvent;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.SessionRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.NotificationService;
import com.ecms_web_application.OC01.service.impl.request.RequestCreatedNotificationListener;
import com.ecms_web_application.OC01.service.impl.request.RequestReviewedNotificationListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnrollmentSystemNotificationTest {
    private static final Long COURSE_ID = 7L;
    private static final Long SESSION_ID = 20L;
    private static final Long ENROLLMENT_ID = 101L;
    private static final Long STUDENT_ID = 2L;
    private static final Long STUDENT_ACCOUNT_ID = 7462L;
    private static final Long INSTRUCTOR_ID = 400L;
    private static final Long ADMIN_ID = 90001L;
    private static final Long ACADEMIC_ADMIN_ID = 90002L;

    @Mock EnrollmentRepository enrollmentRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock AccountRepository accountRepository;
    @Mock SessionRepository sessionRepository;
    @Mock RequestRepository requestRepository;
    @Mock InvoiceRepository invoiceRepository;
    @Mock NotificationService notificationService;

    private Course course;
    private Student student;
    private Enrollment enrollment;
    private Session session;
    private Account admin;
    private Account academicAdmin;

    @BeforeEach
    void setUp() {
        course = new Course();
        course.setId(COURSE_ID);
        course.setTitle("Khóa OFFLINE");

        student = new Student();
        student.setId(STUDENT_ID);
        student.setUserId(STUDENT_ACCOUNT_ID);

        enrollment = new Enrollment();
        enrollment.setId(ENROLLMENT_ID);
        enrollment.setStudentId(STUDENT_ID);
        enrollment.setCourseId(COURSE_ID);
        enrollment.setEnrolledBy(INSTRUCTOR_ID);
        enrollment.setStatus(EnrollmentStatus.ACTIVE);

        session = new Session();
        session.setId(SESSION_ID);
        session.setCourse(course);
        session.setSessionNumber(3);
        session.setTitle("Buổi thực hành");
        session.setStartTime(LocalDateTime.of(2026, 11, 30, 9, 0));
        session.setTeacher(account(INSTRUCTOR_ID));

        admin = account(ADMIN_ID);
        academicAdmin = account(ACADEMIC_ADMIN_ID);
    }

    /** 1. Ghi danh thành công → học viên + Admin/Academic Admin. */
    @Test
    void enrollmentCreated_notifiesStudentAndAcademicStaff() {
        when(enrollmentRepository.findById(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(accountRepository.findByRoleCode("ADMIN")).thenReturn(List.of(admin));
        when(accountRepository.findByRoleCode("ACADEMIC_ADMIN")).thenReturn(List.of(academicAdmin));

        new EnrollmentCreatedNotificationListener(
                enrollmentRepository, courseRepository, studentRepository, accountRepository, notificationService)
                .notifyEnrolled(new EnrollmentCreatedEvent(ENROLLMENT_ID));

        List<NotificationRequest> sent = capturedAll(2);
        assertEquals("Ghi danh khóa học thành công", sent.get(0).getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.get(0).getReceiverAccountIds());
        assertEquals("/student/courses", sent.get(0).getExtraData().get("url"));
        assertEquals(List.of(ADMIN_ID, ACADEMIC_ADMIN_ID), sent.get(1).getReceiverAccountIds());
        assertEquals("/admin/enrollments?enrollmentId=" + ENROLLMENT_ID, sent.get(1).getExtraData().get("url"));
    }

    /** 2. Sau mỗi buổi điểm danh → từng học viên nhận kết quả. */
    @Test
    void attendanceSaved_notifiesEachStudent() {
        Student secondStudent = new Student();
        secondStudent.setId(3L);
        secondStudent.setUserId(7463L);
        Enrollment secondEnrollment = new Enrollment();
        secondEnrollment.setId(102L);
        secondEnrollment.setStudentId(3L);

        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(enrollmentRepository.findById(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        when(enrollmentRepository.findById(102L)).thenReturn(Optional.of(secondEnrollment));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(studentRepository.findById(3L)).thenReturn(Optional.of(secondStudent));

        new SessionAttendanceNotificationListener(
                sessionRepository, enrollmentRepository, studentRepository, notificationService)
                .notifyStudents(new SessionAttendanceSavedEvent(SESSION_ID, COURSE_ID,
                        Map.of(ENROLLMENT_ID, AttendanceStatus.PRESENT, 102L, AttendanceStatus.ABSENT)));

        List<NotificationRequest> sent = capturedAll(2);
        NotificationRequest first = sent.stream()
                .filter(n -> n.getReceiverAccountIds().equals(List.of(STUDENT_ACCOUNT_ID)))
                .findFirst().orElseThrow();
        NotificationRequest second = sent.stream()
                .filter(n -> n.getReceiverAccountIds().equals(List.of(7463L)))
                .findFirst().orElseThrow();
        assertEquals("Kết quả điểm danh buổi học", first.getTitle());
        assertTrue(first.getContent().contains("có mặt"), first.getContent());
        assertEquals("Kết quả điểm danh buổi học", second.getTitle());
        assertTrue(second.getContent().contains("vắng mặt"), second.getContent());
    }

    /** 3. Học viên tạo đơn nghỉ → giảng viên nhận chuông. */
    @Test
    void leaveRequestCreated_notifiesInstructor() {
        Request request = request(99L, RequestType.LEAVE_FEEDBACK, SESSION_ID, STUDENT_ACCOUNT_ID);
        when(requestRepository.findById(99L)).thenReturn(Optional.of(request));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));

        new RequestCreatedNotificationListener(
                requestRepository, sessionRepository, courseRepository, accountRepository, notificationService)
                .notifyTargets(new RequestCreatedEvent(99L));

        NotificationRequest sent = capturedAll(1).get(0);
        assertEquals("Có đơn xin nghỉ phép mới", sent.getTitle());
        assertEquals(List.of(INSTRUCTOR_ID), sent.getReceiverAccountIds());
        assertEquals("/admin/requests?requestId=99", sent.getExtraData().get("url"));
    }

    /** 5. Giảng viên gửi duyệt bảng điểm → Admin/Academic Admin nhận chuông. */
    @Test
    void gradeApprovalRequestCreated_notifiesAcademicStaff() {
        Request request = request(100L, RequestType.COURSE_GRADE_APPROVAL, COURSE_ID, INSTRUCTOR_ID);
        when(requestRepository.findById(100L)).thenReturn(Optional.of(request));
        when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(accountRepository.findByRoleCode("ADMIN")).thenReturn(List.of(admin));
        when(accountRepository.findByRoleCode("ACADEMIC_ADMIN")).thenReturn(List.of(academicAdmin));

        new RequestCreatedNotificationListener(
                requestRepository, sessionRepository, courseRepository, accountRepository, notificationService)
                .notifyTargets(new RequestCreatedEvent(100L));

        NotificationRequest sent = capturedAll(1).get(0);
        assertEquals("Bảng điểm cuối khóa chờ phê duyệt", sent.getTitle());
        assertEquals(List.of(ADMIN_ID, ACADEMIC_ADMIN_ID), sent.getReceiverAccountIds());
        assertEquals("/admin/requests?requestId=100", sent.getExtraData().get("url"));
    }

    /** 4. Giảng viên duyệt đơn nghỉ → học viên nhận chuông. */
    @Test
    void leaveApproved_notifiesStudent() {
        Request request = request(99L, RequestType.LEAVE_FEEDBACK, SESSION_ID, STUDENT_ACCOUNT_ID);
        when(requestRepository.findById(99L)).thenReturn(Optional.of(request));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));

        reviewListener().notifyRequester(new RequestReviewedEvent(99L, true));

        NotificationRequest sent = capturedAll(1).get(0);
        assertEquals("Đơn xin nghỉ phép đã được duyệt", sent.getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.getReceiverAccountIds());
        assertEquals("/student/schedule", sent.getExtraData().get("url"));
    }

    /** 6. Admin/Academic Admin duyệt bảng điểm → giảng viên + học viên nhận chuông. */
    @Test
    void gradeApproved_notifiesInstructorAndStudents() {
        Request request = request(100L, RequestType.COURSE_GRADE_APPROVAL, COURSE_ID, INSTRUCTOR_ID);
        Account courseTeacher = account(401L);
        course.setTeacher(courseTeacher);
        when(requestRepository.findById(100L)).thenReturn(Optional.of(request));
        when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(enrollmentRepository.findByCourseIdOrderByEnrolledAtAscIdAsc(COURSE_ID))
                .thenReturn(List.of(enrollment));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));

        reviewListener().notifyRequester(new RequestReviewedEvent(100L, true));

        List<NotificationRequest> sent = capturedAll(2);
        assertEquals("Bảng điểm cuối khóa đã được phê duyệt", sent.get(0).getTitle());
        assertEquals(List.of(INSTRUCTOR_ID, 401L), sent.get(0).getReceiverAccountIds());
        assertEquals("/admin/requests?requestId=100", sent.get(0).getExtraData().get("url"));
        assertEquals("Bảng điểm cuối khóa đã được phê duyệt", sent.get(1).getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.get(1).getReceiverAccountIds());
        assertEquals("/student/grades", sent.get(1).getExtraData().get("url"));
    }

    /** 7. Giảng viên xét hoàn thành → học viên nhận kết quả. */
    @Test
    void completionReviewed_notifiesStudent() {
        enrollment.setStatus(EnrollmentStatus.COMPLETED);
        enrollment.setCompletedBy(INSTRUCTOR_ID);
        when(enrollmentRepository.findById(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));

        new EnrollmentCompletedNotificationListener(
                enrollmentRepository, courseRepository, studentRepository, notificationService)
                .notifyStudent(new EnrollmentCompletedEvent(ENROLLMENT_ID, CompletionResult.PASSED));

        NotificationRequest sent = capturedAll(1).get(0);
        assertEquals("Kết quả hoàn thành khóa học", sent.getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.getReceiverAccountIds());
        assertTrue(sent.getContent().contains("Đạt"), sent.getContent());
        assertEquals("/student/courses", sent.getExtraData().get("url"));
    }

    private RequestReviewedNotificationListener reviewListener() {
        return new RequestReviewedNotificationListener(
                requestRepository, invoiceRepository, sessionRepository, courseRepository,
                enrollmentRepository, studentRepository, notificationService);
    }

    private Account account(Long id) {
        Account account = new Account();
        account.setId(id);
        account.setIsActive(true);
        account.setDeletedAt(null);
        return account;
    }

    private Request request(Long id, RequestType type, Long targetId, Long requesterId) {
        Request request = new Request();
        request.setId(id);
        request.setRequestCode("REQ-TEST-" + id);
        request.setRequestType(type);
        request.setTargetEntityType(type.getTargetEntityType());
        request.setTargetEntityId(targetId);
        request.setRequesterId(requesterId);
        request.setDescription("Lý do mẫu");
        request.setPayload(Map.of());
        return request;
    }

    private List<NotificationRequest> capturedAll(int expected) {
        ArgumentCaptor<NotificationRequest> captor = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationService, atLeastOnce()).sendNotification(captor.capture());
        assertEquals(expected, captor.getAllValues().size());
        return captor.getAllValues();
    }
}
