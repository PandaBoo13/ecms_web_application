package com.ecms_web_application.OC01.service.impl.enrollment;

import com.ecms_web_application.OC01.entity.Enrollment;
import com.ecms_web_application.OC01.entity.EnrollmentStatusLog;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseStatus;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.EnrollmentStatusLogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnrollmentActivationSchedulerTest {

    @Mock EnrollmentRepository enrollmentRepository;
    @Mock EnrollmentStatusLogRepository statusLogRepository;
    @Mock CourseRepository courseRepository;
    @Mock ApplicationEventPublisher eventPublisher;
    @InjectMocks EnrollmentActivationScheduler scheduler;

    @Test
    void pendingEnrollmentBecomesActiveWhenOfflineCourseStartsToday() {
        Course course = course(CourseType.OFFLINE, CourseStatus.ONGOING, LocalDate.now());
        Enrollment enrollment = enrollment(1L, 10L);

        when(enrollmentRepository.findByStatus(EnrollmentStatus.PENDING)).thenReturn(List.of(enrollment));
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));

        scheduler.activateStartedOfflineEnrollments();

        assertEquals(EnrollmentStatus.ACTIVE, enrollment.getStatus());
        assertNotNull(enrollment.getUpdatedAt());
        verify(enrollmentRepository).save(enrollment);

        ArgumentCaptor<EnrollmentStatusLog> logCaptor = ArgumentCaptor.forClass(EnrollmentStatusLog.class);
        verify(statusLogRepository).save(logCaptor.capture());
        EnrollmentStatusLog log = logCaptor.getValue();
        assertEquals(1L, log.getEnrollmentId());
        assertEquals(EnrollmentStatus.PENDING, log.getOldStatus());
        assertEquals(EnrollmentStatus.ACTIVE, log.getNewStatus());
    }

    @Test
    void pendingEnrollmentStaysPendingBeforeCourseStartDate() {
        Course course = course(CourseType.OFFLINE, CourseStatus.ONGOING, LocalDate.now().plusDays(1));
        Enrollment enrollment = enrollment(1L, 10L);

        when(enrollmentRepository.findByStatus(EnrollmentStatus.PENDING)).thenReturn(List.of(enrollment));
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));

        scheduler.activateStartedOfflineEnrollments();

        assertEquals(EnrollmentStatus.PENDING, enrollment.getStatus());
        verify(enrollmentRepository, never()).save(any());
        verify(statusLogRepository, never()).save(any());
    }

    @Test
    void pendingEnrollmentStaysPendingWhenCourseNotOngoing() {
        Course course = course(CourseType.OFFLINE, CourseStatus.PUBLISHED, LocalDate.now());
        Enrollment enrollment = enrollment(1L, 10L);

        when(enrollmentRepository.findByStatus(EnrollmentStatus.PENDING)).thenReturn(List.of(enrollment));
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));

        scheduler.activateStartedOfflineEnrollments();

        assertEquals(EnrollmentStatus.PENDING, enrollment.getStatus());
        verify(enrollmentRepository, never()).save(any());
        verify(statusLogRepository, never()).save(any());
    }

    @Test
    void onlineCourseEnrollmentsAreNotTouchedByCron() {
        Course course = course(CourseType.ONLINE, CourseStatus.ONGOING, LocalDate.now());
        Enrollment enrollment = enrollment(1L, 10L);

        when(enrollmentRepository.findByStatus(EnrollmentStatus.PENDING)).thenReturn(List.of(enrollment));
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));

        scheduler.activateStartedOfflineEnrollments();

        assertEquals(EnrollmentStatus.PENDING, enrollment.getStatus());
        verify(enrollmentRepository, never()).save(any());
        verify(statusLogRepository, never()).save(any());
    }

    @Test
    void usesVietnamDateInsteadOfJvmDefaultTimeZone() {
        LocalDate vnToday = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1);
        Course course = course(CourseType.OFFLINE, CourseStatus.ONGOING, vnToday);
        Enrollment enrollment = enrollment(1L, 10L);

        when(enrollmentRepository.findByStatus(EnrollmentStatus.PENDING)).thenReturn(List.of(enrollment));
        when(courseRepository.findById(10L)).thenReturn(Optional.of(course));

        // Ngày VN = ngày mặc định JVM + 1 → code cũ (LocalDate.now()) sẽ bỏ qua, code mới vẫn kích hoạt.
        try (MockedStatic<LocalDate> mocked = mockStatic(LocalDate.class, CALLS_REAL_METHODS)) {
            mocked.when(() -> LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))).thenReturn(vnToday);
            scheduler.activateStartedOfflineEnrollments();
        }

        assertEquals(EnrollmentStatus.ACTIVE, enrollment.getStatus());
        verify(enrollmentRepository).save(enrollment);
    }

    @Test
    void courseActivationActivatesAllPendingEnrollmentsOfThatCourse() {
        Enrollment first = enrollment(1L, 10L);
        Enrollment second = enrollment(2L, 10L);
        when(enrollmentRepository.findByCourseIdAndStatus(10L, EnrollmentStatus.PENDING))
                .thenReturn(List.of(first, second));

        int activated = scheduler.activatePendingEnrollmentsForCourse(10L);

        assertEquals(2, activated);
        assertEquals(EnrollmentStatus.ACTIVE, first.getStatus());
        assertEquals(EnrollmentStatus.ACTIVE, second.getStatus());
        verify(statusLogRepository, org.mockito.Mockito.times(2)).save(any());
    }

    private Course course(CourseType type, CourseStatus status, LocalDate startDate) {
        Course course = new Course();
        course.setId(10L);
        course.setCourseType(type);
        course.setStatus(status);
        course.setStartDate(startDate);
        return course;
    }

    private Enrollment enrollment(Long id, Long courseId) {
        Enrollment enrollment = new Enrollment();
        enrollment.setId(id);
        enrollment.setCourseId(courseId);
        enrollment.setStatus(EnrollmentStatus.PENDING);
        return enrollment;
    }
}
