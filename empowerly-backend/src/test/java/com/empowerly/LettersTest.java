package com.empowerly;

import com.empowerly.dto.AppointmentLetterDTO;
import com.empowerly.dto.OfferLetterDTO;
import com.empowerly.model.AppointmentLetter;
import com.empowerly.model.OfferLetter;
import com.empowerly.model.User;
import com.empowerly.repository.AppointmentLetterRepository;
import com.empowerly.repository.OfferLetterRepository;
import com.empowerly.repository.UserRepository;
import com.empowerly.service.AuditLogService;
import com.empowerly.service.DocumentGenerationService;
import com.empowerly.service.LetterTemplates;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LettersTest {

    private final OfferLetterRepository offers = mock(OfferLetterRepository.class);
    private final AppointmentLetterRepository appointments = mock(AppointmentLetterRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final Map<String, Object> saved = new HashMap<>();
    private final DocumentGenerationService letters = new DocumentGenerationService(offers, appointments,
            mock(AuditLogService.class), users, new LetterTemplates("Ishaan"));

    @BeforeEach
    void storage() {
        when(offers.save(any())).thenAnswer(i -> { OfferLetter l = i.getArgument(0); l.setId("6770a1b2c3d4e5f6a7b8c9d0"); saved.put("o", l); return l; });
        when(offers.findById(any())).thenAnswer(i -> Optional.ofNullable((OfferLetter) saved.get("o")));
        when(appointments.save(any())).thenAnswer(i -> { AppointmentLetter l = i.getArgument(0); l.setId("6770a1b2c3d4e5f6a7b8c9d1"); saved.put("a", l); return l; });
        when(appointments.findById(any())).thenAnswer(i -> Optional.ofNullable((AppointmentLetter) saved.get("a")));
    }

    private User maker(String name, User.Role role) {
        User u = new User();
        u.setId("maker");
        u.setName(name);
        u.setEmail("maker@example.com");
        u.setRole(role);
        when(users.findById("maker")).thenReturn(Optional.of(u));
        return u;
    }

    private byte[] offer(String name, String department, LocalDate joining, User maker) {
        OfferLetterDTO d = new OfferLetterDTO();
        d.setEmployeeName(name);
        d.setEmail("asha.rao@example.com");
        d.setPosition("Accounts Executive");
        d.setDepartment(department);
        d.setSalary(1250000d);
        d.setJoiningDate(joining);
        return letters.getOfferLetterPdf(letters.generateOfferLetter(d, maker).getId());
    }

    private static String read(byte[] pdf) throws IOException {
        try (PdfDocument doc = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdf)))) {
            StringBuilder all = new StringBuilder();
            for (int i = 1; i <= doc.getNumberOfPages(); i++) {
                all.append(PdfTextExtractor.getTextFromPage(doc.getPage(i))).append('\n');
            }
            return all.toString().replaceAll("\\s+", " ");
        }
    }

    private static void keep(String name, byte[] pdf) throws IOException {
        Files.createDirectories(Path.of("target/letters"));
        Files.write(Path.of("target/letters", name), pdf);
    }

    @Test
    void offerSaysTheRightThings() throws IOException {
        byte[] pdf = offer("Asha Rao", "Finance", LocalDate.now().plusDays(30), maker("Shweta Verma", User.Role.HR));
        keep("offer.pdf", pdf);
        assertTrue(read(pdf).contains("Page 2 of 2"));
        String page = read(pdf);
        assertTrue(page.contains("₹12,50,000"), page);
        assertTrue(page.contains("Rupees Twelve Lakh Fifty Thousand only"));
        assertTrue(page.contains("reconcile accounts"));
        assertFalse(page.contains("code reviews"));
        assertTrue(page.contains("I accept this offer"));
        assertTrue(page.contains("Shweta Verma") && page.contains("Human Resources, Empowerly"));
        assertTrue(page.contains("maker@example.com"));
        assertFalse(page.contains("XXXX"));
        assertFalse(page.contains("{{"));
    }

    @Test
    void appointmentKeepsEveryTerm() throws IOException {
        AppointmentLetterDTO d = new AppointmentLetterDTO();
        d.setEmployeeName("Asha Rao");
        d.setEmail("asha.rao@example.com");
        d.setPosition("Backend Engineer");
        d.setDepartment("Backend");
        d.setSalary(1800000d);
        d.setJoiningDate(LocalDate.now().plusDays(14));
        d.setWorkLocation("Noida");
        d.setReportingTo("Kabir Mehta");
        byte[] pdf = letters.getAppointmentLetterPdf(letters.generateAppointmentLetter(d, maker("Ishaan Verma", User.Role.ADMIN)).getId());
        keep("appointment.pdf", pdf);
        assertTrue(read(pdf).contains("Page 2 of 2"));
        String page = read(pdf);
        for (String term : new String[] { "Noida", "Kabir Mehta", "3 months", "30 days", "Intellectual property",
                "Confidentiality", "Code of Conduct", "I accept these terms", "Administration" }) {
            assertTrue(page.contains(term), term);
        }
    }

    @Test
    void onlyTheOwnersLettersCarryTheSignature() throws IOException {
        int others = offer("A", "HR", LocalDate.now().plusDays(30), maker("Shweta Verma", User.Role.HR)).length;
        int owners = offer("A", "HR", LocalDate.now().plusDays(30), maker("ishaan verma", User.Role.HR)).length;
        assertTrue(owners > others + 1000, owners + " vs " + others);
    }

    @Test
    void typedTextCannotAddPicturesOrFilesOrEscapeTheFileName() throws IOException {
        byte[] pdf = offer("../../x <img src='file:///etc/passwd'> {{salary}}", "Marketing", LocalDate.now(), maker("HR", User.Role.HR));
        String page = read(pdf);
        assertTrue(page.contains("<img src='file:///etc/passwd'> {{salary}}"), page);
        assertTrue(page.contains("as soon as you can"));
        String file = ((OfferLetter) saved.get("o")).getPdfFileName();
        assertFalse(file.contains("/") || file.contains(".."), file);
    }

    @Test
    void theAnswerDateIsNeverInThePast() throws IOException {
        String page = read(offer("Asha", "HR", LocalDate.now().plusDays(4), maker("HR", User.Role.HR)));
        String day = LocalDate.now().plusDays(3).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH));
        assertTrue(page.contains("on or before " + day), page);
    }

    @Test
    void olderLettersKeepTheirOriginalFile() throws IOException {
        Path file = Files.createTempFile("letter", ".pdf");
        Files.writeString(file, "the original");
        offer("Asha", "HR", LocalDate.now().plusDays(30), maker("HR", User.Role.HR));
        ((OfferLetter) saved.get("o")).setPdfPath(file.toString());
        assertEquals("the original", new String(letters.getOfferLetterPdf("x")));
        Files.delete(file);
        assertTrue(read(letters.getOfferLetterPdf("x")).contains("Dear Asha"));
    }
}
