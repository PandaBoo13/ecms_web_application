package com.ecms_web_application.OC01.service.impl.enrollment;

import com.ecms_web_application.OC01.entity.Account;
import com.ecms_web_application.OC01.entity.Enrollment;
import com.ecms_web_application.OC01.entity.Invoice;
import com.ecms_web_application.OC01.entity.Student;
import com.ecms_web_application.OC01.entity.enums.InvoiceStatus;
import com.ecms_web_application.OC01.entity.enums.InvoiceType;
import com.ecms_web_application.OC01.event.EnrollmentCreatedEvent;
import com.ecms_web_application.OC01.repository.AccountRepository;
import com.ecms_web_application.OC01.repository.CourseRepository;
import com.ecms_web_application.OC01.repository.EnrollmentRepository;
import com.ecms_web_application.OC01.repository.InvoiceRepository;
import com.ecms_web_application.OC01.repository.RoleRepository;
import com.ecms_web_application.OC01.repository.StudentRepository;
import com.ecms_web_application.OC01.service.EmailService;
import com.ecms_web_application.OC01.service.impl.TemporaryCredentialStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EnrollmentAccountProvisioningListenerTest {
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock InvoiceRepository invoiceRepository;
    @Mock StudentRepository studentRepository;
    @Mock CourseRepository courseRepository;
    @Mock AccountRepository accountRepository;
    @Mock RoleRepository roleRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock EmailService emailService;
    @Mock TemporaryCredentialStore credentialStore;
    @InjectMocks EnrollmentAccountProvisioningListener listener;

    private Enrollment enrollment;
    private Student student;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(listener, "loginUrl", "/login");
        enrollment = new Enrollment();
        enrollment.setId(1L);
        enrollment.setStudentId(2L);
        enrollment.setCourseId(3L);
        student = new Student();
        student.setId(2L);
        student.setEmail("student@example.com");
        student.setFullName("Student");
        student.setStudentCode("ST001");
        when(enrollmentRepository.findById(1L)).thenReturn(Optional.of(enrollment));
        when(studentRepository.findById(2L)).thenReturn(Optional.of(student));
    }

    private void stubAccountSave() {
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> {
            Account account = invocation.getArgument(0);
            account.setId(10L);
            return account;
        });
    }

    private void stubPaidInvoice() {
        enrollment.setInvoiceId(4L);
        Invoice invoice = new Invoice();
        invoice.setType(InvoiceType.TUITION_PAYMENT);
        invoice.setStatus(InvoiceStatus.PAID);
        when(invoiceRepository.findById(4L)).thenReturn(Optional.of(invoice));
    }

    @Test
    void paidEnrollment_issuesTemporaryPasswordAndSkipsSeparateEmail() {
        stubPaidInvoice();
        stubAccountSave();
        when(credentialStore.issue("student@example.com")).thenReturn("temporary-test-password");
        when(passwordEncoder.encode("temporary-test-password")).thenReturn("encoded");

        listener.onEnrollmentCreated(new EnrollmentCreatedEvent(1L));

        verify(passwordEncoder).encode("temporary-test-password");
        verify(accountRepository).save(any(Account.class));
        verifyNoInteractions(emailService);
    }

    @Test
    void unpaidEnrollment_sendsCredentialsSeparately() {
        stubAccountSave();
        when(passwordEncoder.encode("Password123@")).thenReturn("encoded");

        listener.onEnrollmentCreated(new EnrollmentCreatedEvent(1L));

        verifyNoInteractions(credentialStore);
        verify(emailService).sendStudentAccountCredentialsEmail(
                "student@example.com", "Student", "ST001", "Password123@", "Khóa học #3", "/login");
    }

    @Test
    void paidEnrollmentWithEmptyPassword_doesNotCreateAccount() {
        stubPaidInvoice();
        when(credentialStore.issue("student@example.com")).thenReturn(" ");

        listener.onEnrollmentCreated(new EnrollmentCreatedEvent(1L));

        verify(accountRepository, never()).save(any(Account.class));
        verifyNoInteractions(passwordEncoder, emailService);
    }
}
