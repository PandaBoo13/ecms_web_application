package com.ecms_web_application.OC01.service.impl.enrollment;

import com.ecms_web_application.OC01.dto.request.enrollment.RecordFinalScoreRequest;
import com.ecms_web_application.OC01.dto.response.enrollment.EnrollmentResponse;
import com.ecms_web_application.OC01.dto.response.enrollment.FinalScoreImportResponse;
import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Enrollment;
import com.ecms_web_application.OC01.entity.Role;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.course.Course;
import com.ecms_web_application.OC01.entity.enums.CourseStatus;
import com.ecms_web_application.OC01.entity.enums.CourseType;
import com.ecms_web_application.OC01.entity.enums.EnrollmentStatus;
import com.ecms_web_application.OC01.entity.enums.RequestStatus;
import com.ecms_web_application.OC01.entity.enums.RequestType;
import com.ecms_web_application.OC01.entity.request.Request;
import com.ecms_web_application.OC01.exception.ErrorHandler;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.AttendanceRecordRepository;
import com.ecms_web_application.OC01.repository.AuditLogRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.CourseResourceRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.EnrollmentStatusLogRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.LeadRepository;
import com.ecms_web_application.OC01.repository.ProgressRepository;
import com.ecms_web_application.OC01.repository.RequestRepository;
import com.ecms_web_application.OC01.repository.SessionRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.ProgressCalculationService;
import com.ecms_web_application.OC01.service.StudentService;
import com.ecms_web_application.OC01.service.request.RequestService;
import jakarta.persistence.EntityManager;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinalScoreEntryTest {

    private static final Long COURSE_ID = 10L;
    private static final Long ENROLLMENT_ID = 50L;
    private static final Long STUDENT_ID = 60L;
    private static final Long TEACHER_ID = 99L;

    @Mock EnrollmentRepository enrollmentRepository;
    @Mock AuditLogRepository auditLogRepository;
    @Mock EnrollmentStatusLogRepository statusLogRepository;
    @Mock StudentService studentService;
    @Mock AttendanceRecordRepository attendanceRepository;
    @Mock InvoiceRepository invoiceRepository;
    @Mock LeadRepository leadRepository;
    @Mock CourseRepository courseRepository;
    @Mock StudentRepository studentRepository;
    @Mock AccountRepository accountRepository;
    @Mock SessionRepository sessionRepository;
    @Mock CourseResourceRepository courseResourceRepository;
    @Mock ProgressRepository progressRepository;
    @Mock ProgressCalculationService progressCalculationService;
    @Mock EntityManager entityManager;
    @Mock PlatformTransactionManager transactionManager;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock RequestRepository requestRepository;
    @Mock RequestService requestService;
    @InjectMocks EnrollmentServiceImpl service;

    private Course course;
    private Enrollment enrollment;

    @BeforeEach
    void setUp() {
        login("INSTRUCTOR", TEACHER_ID);

        Account teacher = account(TEACHER_ID, "INSTRUCTOR");
        course = new Course();
        course.setId(COURSE_ID);
        course.setCode("CRS-SCORE");
        course.setTitle("Khóa nhập điểm");
        course.setCourseType(CourseType.OFFLINE);
        course.setStatus(CourseStatus.FINISHED);
        course.setTeacher(teacher);

        enrollment = new Enrollment();
        enrollment.setId(ENROLLMENT_ID);
        enrollment.setCourseId(COURSE_ID);
        enrollment.setStudentId(STUDENT_ID);
        enrollment.setStatus(EnrollmentStatus.ACTIVE);
        enrollment.setEnrolledAt(LocalDateTime.now().minusDays(30));

        Student student = new Student();
        student.setId(STUDENT_ID);
        student.setUserId(5L);
        student.setStudentCode("SV-SCORE");
        student.setFullName("Học viên điểm số");
        student.setEmail("hv@ecms.vn");
        student.setPhone("0900000000");

        lenient().when(courseRepository.findById(COURSE_ID)).thenReturn(Optional.of(course));
        lenient().when(enrollmentRepository.findByIdForUpdate(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        lenient().when(enrollmentRepository.findById(ENROLLMENT_ID)).thenReturn(Optional.of(enrollment));
        lenient().when(enrollmentRepository.save(any(Enrollment.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(enrollmentRepository.findByCourseIdOrderByEnrolledAtAscIdAsc(COURSE_ID))
                .thenReturn(List.of(enrollment));
        lenient().when(studentRepository.findById(STUDENT_ID)).thenReturn(Optional.of(student));
        lenient().when(accountRepository.findById(5L)).thenReturn(Optional.of(account(5L, "STUDENT")));
        lenient().when(invoiceRepository.findById(any())).thenReturn(Optional.empty());
        lenient().when(attendanceRepository.countThresholdAbsences(any(), any(), any())).thenReturn(0L);
        lenient().when(requestRepository.existsByRequestTypeAndTargetEntityTypeAndTargetEntityIdAndStatus(
                RequestType.COURSE_GRADE_APPROVAL, "COURSE", COURSE_ID, RequestStatus.PENDING))
                .thenReturn(false);
        lenient().when(requestRepository.findLatestByTargetAndType(
                "COURSE", COURSE_ID, RequestType.COURSE_GRADE_APPROVAL))
                .thenReturn(Optional.empty());
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void instructorRecordsFinalScore() {
        EnrollmentResponse response = service.recordFinalScore(
                ENROLLMENT_ID, scoreRequest(new BigDecimal("85.5")));

        assertEquals(0, new BigDecimal("85.5").compareTo(enrollment.getFinalScore()));
        assertEquals(TEACHER_ID, enrollment.getScoreRecordedBy());
        assertNotNull(enrollment.getScoreRecordedAt());
        assertNotNull(enrollment.getUpdatedAt());
        assertEquals(0, new BigDecimal("85.5").compareTo(response.finalScore()));
        assertEquals(TEACHER_ID, response.scoreRecordedBy());
        verify(enrollmentRepository).save(enrollment);
    }

    @Test
    void scoreAboveMaxIsRejected() {
        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.recordFinalScore(ENROLLMENT_ID, scoreRequest(new BigDecimal("101"))));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertEquals("Điểm phải từ 0 đến 100 và tối đa 2 chữ số thập phân", error.getMessage());
        verify(enrollmentRepository, never()).save(any(Enrollment.class));
    }

    @Test
    void scoreWithThreeDecimalsIsRejected() {
        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.recordFinalScore(ENROLLMENT_ID, scoreRequest(new BigDecimal("85.123"))));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verify(enrollmentRepository, never()).save(any(Enrollment.class));
    }

    @Test
    void pendingGradeReviewLocksFinalScoreEntry() {
        when(requestRepository.existsByRequestTypeAndTargetEntityTypeAndTargetEntityIdAndStatus(
                RequestType.COURSE_GRADE_APPROVAL, "COURSE", COURSE_ID, RequestStatus.PENDING))
                .thenReturn(true);

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.recordFinalScore(ENROLLMENT_ID, scoreRequest(new BigDecimal("90"))));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Bảng điểm đang chờ Quản trị viên duyệt — hãy thu hồi bảng điểm để chỉnh sửa",
                error.getMessage());
        verify(enrollmentRepository, never()).save(any(Enrollment.class));
    }

    @Test
    void approvedGradeSheetLocksFinalScoreEntry() {
        Request approved = new Request();
        approved.setStatus(RequestStatus.APPROVED);
        when(requestRepository.findLatestByTargetAndType(
                "COURSE", COURSE_ID, RequestType.COURSE_GRADE_APPROVAL))
                .thenReturn(Optional.of(approved));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.recordFinalScore(ENROLLMENT_ID, scoreRequest(new BigDecimal("90"))));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertTrue(error.getMessage().contains("Bảng điểm đã được Quản trị viên phê duyệt"));
        verify(enrollmentRepository, never()).save(any(Enrollment.class));
    }

    @Test
    void teacherWhoDoesNotOwnCourseCannotRecordScore() {
        course.setTeacher(account(123L, "INSTRUCTOR"));

        ErrorHandler error = assertThrows(ErrorHandler.class,
                () -> service.recordFinalScore(ENROLLMENT_ID, scoreRequest(new BigDecimal("90"))));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verify(enrollmentRepository, never()).save(any(Enrollment.class));
    }

    @Test
    void importingExcelUpdatesFinalScores() throws Exception {
        FinalScoreImportResponse response = service.importFinalScores(
                COURSE_ID, scoreExcel(enrollment.getId(), "85.50"));

        assertEquals(1, response.updated());
        assertEquals(0, response.skipped());
        assertTrue(response.issues().isEmpty());
        assertEquals(0, new BigDecimal("85.50").compareTo(enrollment.getFinalScore()));
        assertEquals(TEACHER_ID, enrollment.getScoreRecordedBy());
        verify(enrollmentRepository).save(enrollment);
    }

    private RecordFinalScoreRequest scoreRequest(BigDecimal score) {
        RecordFinalScoreRequest request = new RecordFinalScoreRequest();
        request.setFinalScore(score);
        return request;
    }

    private MockMultipartFile scoreExcel(Long enrollmentId, String score) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Diem");
            Row meta = sheet.createRow(1);
            meta.createCell(0).setCellValue("COURSE_ID");
            meta.createCell(1).setCellValue(COURSE_ID);

            Row header = sheet.createRow(4);
            String[] headers = {"enrollment_id", "student_code", "student_name", "email", "status", "final_score"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }

            Row row = sheet.createRow(5);
            row.createCell(0).setCellValue(enrollmentId);
            row.createCell(1).setCellValue("SV-SCORE");
            row.createCell(2).setCellValue("Học viên điểm số");
            row.createCell(3).setCellValue("hv@ecms.vn");
            row.createCell(4).setCellValue("ACTIVE");
            row.createCell(5).setCellValue(score);

            workbook.write(out);
            return new MockMultipartFile("file", "scores.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }

    private void login(String roleCode, Long accountId) {
        Account account = account(accountId, roleCode);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(account, null, List.of()));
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
