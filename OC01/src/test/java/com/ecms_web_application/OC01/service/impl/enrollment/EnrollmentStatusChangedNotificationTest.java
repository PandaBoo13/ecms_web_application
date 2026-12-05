package com.ecms_web_application.OC01.service.impl.enrollment;

import com.ecms_web_application.OC01.dto.request.NotificationRequest;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Enrollment;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.event.EnrollmentStatusChangedEvent;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.EmailService;
import com.ecms_web_application.OC01.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnrollmentStatusChangedNotificationTest {
    private static final Long ENROLLMENT_ID = 1L;
    private static final Long COURSE_ID = 7L;
    private static final Long STUDENT_ID = 2L;
    private static final Long STUDENT_ACCOUNT_ID = 7462L;
    private static final Long INSTRUCTOR_ID = 400L;
    private static final Long ADMIN_ID = 90001L;

    @Mock EnrollmentRepository enrollmentRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock NotificationService notificationService;
    @Mock EmailService emailService;

    private Enrollment enrollment;
    private Course course;
    private Student student;

    @BeforeEach
    void setUp() {
        enrollment = new Enrollment();
        enrollment.setId(ENROLLMENT_ID);
        enrollment.setStudentId(STUDENT_ID);
        enrollment.setCourseId(COURSE_ID);

        course = new Course();
        course.setId(COURSE_ID);
        course.setTitle("Khóa OFFLINE");
        Account teacher = new Account();
        teacher.setId(INSTRUCTOR_ID);
        course.setTeacher(teacher);

        student = new Student();
        student.setId(STUDENT_ID);
        student.setUserId(STUDENT_ACCOUNT_ID);
        student.setFullName("Vĩnh Thanh");
        student.setEmail("vinh.thanh.2@student.tinovation.edu.vn");
    }

    /** 1. Khai giảng: PENDING → ACTIVE → học viên nhận chuông. */
    @Test
    void pendingToActive_notifiesStudent() {
        stubBase();
        listener().notifyByStatus(new EnrollmentStatusChangedEvent(
                ENROLLMENT_ID, EnrollmentStatus.PENDING, EnrollmentStatus.ACTIVE,
                "Tự động kích hoạt khi khóa học chính thức khai giảng", null));

        NotificationRequest sent = captured(1).get(0);
        assertEquals("Trạng thái ghi danh: Đang học", sent.getTitle());
        assertEquals(List.of(STUDENT_ACCOUNT_ID), sent.getReceiverAccountIds());
        assertEquals("/student/courses", sent.getExtraData().get("targetUrl"));
        assertEquals("PENDING", sent.getExtraData().get("oldStatus"));
        assertEquals("ACTIVE", sent.getExtraData().get("newStatus"));
    }

    /** 2. Bảo lưu: ACTIVE → RESERVED → học viên + giảng viên nhận chuông. */
    @Test
    void activeToReserved_notifiesStudentAndInstructor() {
        enrollment.setHoldStartDate(LocalDate.of(2026, 12, 1));
        enrollment.setHoldEndDate(LocalDate.of(2026, 12, 31));
        stubBase();
        listener().notifyByStatus(new EnrollmentStatusChangedEvent(
                ENROLLMENT_ID, EnrollmentStatus.ACTIVE, EnrollmentStatus.RESERVED,
                "Bảo lưu học kỳ mới", ADMIN_ID));

        List<NotificationRequest> sent = captured(2);
        NotificationRequest forStudent = byReceiver(sent, STUDENT_ACCOUNT_ID);
        NotificationRequest forInstructor = byReceiver(sent, INSTRUCTOR_ID);
        assertEquals("Hồ sơ bảo lưu thành công", forStudent.getTitle());
        assertEquals("/student/courses", forStudent.getExtraData().get("targetUrl"));
        assertTrue(forStudent.getContent().contains("01/12/2026"), forStudent.getContent());
        assertEquals(ADMIN_ID, forStudent.getSenderAccountId());
        assertEquals("Hồ sơ bảo lưu thành công", forInstructor.getTitle());
        assertEquals("/admin/enrollments?enrollmentId=" + ENROLLMENT_ID,
                forInstructor.getExtraData().get("targetUrl"));
    }

    /** 3. Chấm dứt ghi danh → giảng viên nhận chuông, học viên không nhận. */
    @Test
    void toTerminated_notifiesInstructorOnly() {
        stubBase();
        listener().notifyByStatus(new EnrollmentStatusChangedEvent(
                ENROLLMENT_ID, EnrollmentStatus.ACTIVE, EnrollmentStatus.TERMINATED,
                "Học viên chuyển trường", ADMIN_ID));

        List<NotificationRequest> sent = captured(1);
        assertEquals("Ghi danh đã chấm dứt", sent.get(0).getTitle());
        assertEquals(List.of(INSTRUCTOR_ID), sent.get(0).getReceiverAccountIds());
        assertTrue(sent.get(0).getContent().contains("Học viên chuyển trường"), sent.get(0).getContent());
    }

    /** 3b. Bảo lưu → Chấm dứt ghi danh → giảng viên vẫn nhận chuông. */
    @Test
    void reservedToTerminated_notifiesInstructor() {
        stubBase();
        listener().notifyByStatus(new EnrollmentStatusChangedEvent(
                ENROLLMENT_ID, EnrollmentStatus.RESERVED, EnrollmentStatus.TERMINATED,
                "Học viên thôi học sau bảo lưu", ADMIN_ID));

        List<NotificationRequest> sent = captured(1);
        assertEquals("Ghi danh đã chấm dứt", sent.get(0).getTitle());
        assertEquals(List.of(INSTRUCTOR_ID), sent.get(0).getReceiverAccountIds());
        assertTrue(sent.get(0).getContent().contains("Học viên thôi học sau bảo lưu"), sent.get(0).getContent());
    }

    /** 4. Bảo lưu thành công → học viên nhận email. */
    @Test
    void activeToReserved_sendsEmailToStudent() {
        enrollment.setHoldStartDate(LocalDate.of(2026, 12, 1));
        enrollment.setHoldEndDate(LocalDate.of(2026, 12, 31));
        stubBase();

        emailListener().sendReservedEmail(new EnrollmentStatusChangedEvent(
                ENROLLMENT_ID, EnrollmentStatus.ACTIVE, EnrollmentStatus.RESERVED,
                "Bảo lưu học kỳ mới", ADMIN_ID));

        verify(emailService).sendEnrollmentReservedEmail(
                student.getEmail(), student.getFullName(), course.getTitle(),
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "Bảo lưu học kỳ mới");
    }

    /** 5. Hoàn thành đã có listener riêng → không gửi trùng chuông. */
    @Test
    void completed_isIgnoredByStatusListener() {
        stubBase();
        listener().notifyByStatus(new EnrollmentStatusChangedEvent(
                ENROLLMENT_ID, EnrollmentStatus.ACTIVE, EnrollmentStatus.COMPLETED, null, INSTRUCTOR_ID));

        verifyNoInteractions(notificationService);
    }

    private void stubBase() {
        when(enrollmentRepository.findById(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
    }

    private EnrollmentStatusChangedNotificationListener listener() {
        return new EnrollmentStatusChangedNotificationListener(
                enrollmentRepository, courseRepository, studentRepository, notificationService);
    }

    private EnrollmentReservedEmailListener emailListener() {
        return new EnrollmentReservedEmailListener(
                enrollmentRepository, courseRepository, studentRepository, emailService);
    }

    private NotificationRequest byReceiver(List<NotificationRequest> sent, Long accountId) {
        return sent.stream()
                .filter(n -> n.getReceiverAccountIds().equals(List.of(accountId)))
                .findFirst().orElseThrow();
    }

    private List<NotificationRequest> captured(int expected) {
        ArgumentCaptor<NotificationRequest> captor = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationService, atLeastOnce()).sendNotification(captor.capture());
        assertEquals(expected, captor.getAllValues().size());
        return captor.getAllValues();
    }
}
