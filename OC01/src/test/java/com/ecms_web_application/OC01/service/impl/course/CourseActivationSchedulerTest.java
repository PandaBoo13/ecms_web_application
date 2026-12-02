package com.ecms_web_application.OC01.service.impl.course;

import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseStatus;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.service.impl.enrollment.EnrollmentActivationScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseActivationSchedulerTest {

    @Mock CourseRepository courseRepository;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock EnrollmentActivationScheduler enrollmentActivationScheduler;
    @InjectMocks CourseActivationScheduler scheduler;

    @Test
    void publishedOfflineCourseOnStartDateBecomesOngoingAndActivatesEnrollments() {
        Course course = course(CourseType.OFFLINE, LocalDate.now());
        when(courseRepository.findByStatus(CourseStatus.PUBLISHED)).thenReturn(List.of(course));
        when(enrollmentRepository.countByCourseIdAndStatusIn(10L,
                List.of(EnrollmentStatus.PENDING, EnrollmentStatus.ACTIVE))).thenReturn(5L);

        scheduler.activateStartedCourses();

        assertEquals(CourseStatus.ONGOING, course.getStatus());
        verify(courseRepository).save(course);
        verify(enrollmentActivationScheduler).activatePendingEnrollmentsForCourse(10L);
    }

    @Test
    void usesVietnamDateInsteadOfJvmDefaultTimeZone() {
        LocalDate vnToday = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1);
        Course course = course(CourseType.OFFLINE, vnToday);
        when(courseRepository.findByStatus(CourseStatus.PUBLISHED)).thenReturn(List.of(course));
        when(enrollmentRepository.countByCourseIdAndStatusIn(10L,
                List.of(EnrollmentStatus.PENDING, EnrollmentStatus.ACTIVE))).thenReturn(5L);

        try (MockedStatic<LocalDate> mocked = mockStatic(LocalDate.class, CALLS_REAL_METHODS)) {
            mocked.when(() -> LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))).thenReturn(vnToday);
            scheduler.activateStartedCourses();
        }

        assertEquals(CourseStatus.ONGOING, course.getStatus());
        verify(enrollmentActivationScheduler).activatePendingEnrollmentsForCourse(10L);
    }

    @Test
    void courseIsNotActivatedBeforeStartDate() {
        Course course = course(CourseType.OFFLINE, LocalDate.now().plusDays(1));
        when(courseRepository.findByStatus(CourseStatus.PUBLISHED)).thenReturn(List.of(course));

        scheduler.activateStartedCourses();

        assertEquals(CourseStatus.PUBLISHED, course.getStatus());
        verify(courseRepository, never()).save(course);
        verify(enrollmentActivationScheduler, never()).activatePendingEnrollmentsForCourse(10L);
    }

    @Test
    void courseIsNotActivatedWithoutMinimumStudents() {
        Course course = course(CourseType.OFFLINE, LocalDate.now());
        when(courseRepository.findByStatus(CourseStatus.PUBLISHED)).thenReturn(List.of(course));
        when(enrollmentRepository.countByCourseIdAndStatusIn(10L,
                List.of(EnrollmentStatus.PENDING, EnrollmentStatus.ACTIVE))).thenReturn(1L);

        scheduler.activateStartedCourses();

        assertEquals(CourseStatus.PUBLISHED, course.getStatus());
        verify(enrollmentActivationScheduler, never()).activatePendingEnrollmentsForCourse(10L);
    }

    @Test
    void onlineCourseBecomesOngoingWithoutEnrollmentActivation() {
        Course course = course(CourseType.ONLINE, LocalDate.now());
        when(courseRepository.findByStatus(CourseStatus.PUBLISHED)).thenReturn(List.of(course));
        when(enrollmentRepository.countByCourseIdAndStatusIn(10L,
                List.of(EnrollmentStatus.PENDING, EnrollmentStatus.ACTIVE))).thenReturn(5L);

        scheduler.activateStartedCourses();

        assertEquals(CourseStatus.ONGOING, course.getStatus());
        verify(enrollmentActivationScheduler, never()).activatePendingEnrollmentsForCourse(10L);
    }

    private Course course(CourseType type, LocalDate startDate) {
        Course course = new Course();
        course.setId(10L);
        course.setCourseType(type);
        course.setStatus(CourseStatus.PUBLISHED);
        course.setStartDate(startDate);
        course.setMinStudents(5);
        return course;
    }
}
