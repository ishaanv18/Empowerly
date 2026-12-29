package com.empowerly;

import com.empowerly.model.User;
import com.empowerly.service.EmailService;
import com.empowerly.service.EmailTemplates;
import com.empowerly.service.NoticeService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NoticeTest {

    private static User person(String email, boolean verified) {
        User u = new User();
        u.setName(email);
        u.setEmail(email);
        u.setVerified(verified);
        return u;
    }

    @Test
    void oneFailureDoesNotStopTheRestAndUnverifiedAddressesAreSkipped() throws InterruptedException {
        EmailService email = mock(EmailService.class);
        when(email.sendEmail(eq("a@x.test"), any(), any())).thenThrow(new RuntimeException("down"));
        NoticeService notices = new NoticeService(email, new EmailTemplates("art", "site", 5));
        notices.payslipsReady(List.of(person("a@x.test", true), person("b@x.test", false), person("c@x.test", true)), 12, 2026);
        notices.finish();
        verify(email).sendEmail(eq("c@x.test"), eq("Your December 2026 payslip is ready"), contains("payslip is ready"));
        verify(email, never()).sendEmail(eq("b@x.test"), any(), any());
    }
}
