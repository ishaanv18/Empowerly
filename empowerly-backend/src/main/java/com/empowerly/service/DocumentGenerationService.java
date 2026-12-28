package com.empowerly.service;

import com.empowerly.dto.AppointmentLetterDTO;
import com.empowerly.dto.OfferLetterDTO;
import com.empowerly.model.AppointmentLetter;
import com.empowerly.model.OfferLetter;
import com.empowerly.model.User;
import com.empowerly.repository.AppointmentLetterRepository;
import com.empowerly.repository.OfferLetterRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DocumentGenerationService {

    private final OfferLetterRepository offerLetterRepository;
    private final AppointmentLetterRepository appointmentLetterRepository;
    private final AuditLogService auditLogService;
    private final UserRepository userRepository;
    private final LetterTemplates templates;

    public OfferLetter generateOfferLetter(OfferLetterDTO dto, User currentUser) {
        try {
            OfferLetter offerLetter = new OfferLetter();
            offerLetter.setEmployeeName(dto.getEmployeeName());
            offerLetter.setEmail(dto.getEmail());
            offerLetter.setPosition(dto.getPosition());
            offerLetter.setSalary(dto.getSalary());
            offerLetter.setDepartment(dto.getDepartment());
            offerLetter.setJoiningDate(dto.getJoiningDate());
            offerLetter.setGeneratedBy(currentUser.getName());
            offerLetter.setGeneratedById(currentUser.getId());
            offerLetter.setGeneratedAt(LocalDateTime.now());
            offerLetter.setPdfFileName(fileName("Offer", dto.getEmployeeName()));

            OfferLetter saved = offerLetterRepository.save(offerLetter);

            auditLogService.logAction(
                    currentUser.getId(),
                    "DOCUMENT_GENERATE",
                    "DOCUMENT",
                    saved.getId(),
                    "Offer letter generated for: " + dto.getEmployeeName(),
                    Map.of("type", "OFFER_LETTER", "role", dto.getPosition()),
                    null,
                    null);

            return saved;

        } catch (Exception e) {
            throw new RuntimeException("Failed to generate offer letter: " + e.getMessage(), e);
        }
    }

    public AppointmentLetter generateAppointmentLetter(AppointmentLetterDTO dto, User currentUser) {
        try {
            AppointmentLetter appointmentLetter = new AppointmentLetter();
            appointmentLetter.setEmployeeName(dto.getEmployeeName());
            appointmentLetter.setEmail(dto.getEmail());
            appointmentLetter.setPosition(dto.getPosition());
            appointmentLetter.setSalary(dto.getSalary());
            appointmentLetter.setDepartment(dto.getDepartment());
            appointmentLetter.setJoiningDate(dto.getJoiningDate());
            appointmentLetter.setWorkLocation(dto.getWorkLocation());
            appointmentLetter.setReportingTo(dto.getReportingTo());
            appointmentLetter.setGeneratedBy(currentUser.getName());
            appointmentLetter.setGeneratedById(currentUser.getId());
            appointmentLetter.setGeneratedAt(LocalDateTime.now());
            appointmentLetter.setPdfFileName(fileName("Appointment", dto.getEmployeeName()));

            AppointmentLetter saved = appointmentLetterRepository.save(appointmentLetter);

            auditLogService.logAction(
                    currentUser.getId(),
                    "DOCUMENT_GENERATE",
                    "DOCUMENT",
                    saved.getId(),
                    "Appointment letter generated for: " + dto.getEmployeeName(),
                    Map.of("type", "APPOINTMENT_LETTER", "role", dto.getPosition()),
                    null,
                    null);

            return saved;

        } catch (Exception e) {
            throw new RuntimeException("Failed to generate appointment letter: " + e.getMessage(), e);
        }
    }

    private static String fileName(String kind, String name) {
        String safe = name == null ? "" : name.trim().replaceAll("[^\\p{L}\\p{N}]+", "_");
        return kind + "_Letter_" + safe + ".pdf";
    }

    /**
     * The PDF is made again from the saved details each time. The host's disk is wiped on every release, so a file
     * kept there would be lost. Letters made before this change use their original file while it still exists.
     */
    private byte[] original(String path) throws IOException {
        if (path == null) {
            return null;
        }
        Path file = Paths.get(path);
        return Files.isRegularFile(file) ? Files.readAllBytes(file) : null;
    }

    private User signer(String id) {
        return id == null ? null : userRepository.findById(id).orElse(null);
    }

    public List<Map<String, Object>> getAllDocuments() {
        List<Map<String, Object>> allDocuments = new ArrayList<>();

        // Get all offer letters
        List<OfferLetter> offerLetters = offerLetterRepository.findAllByOrderByGeneratedAtDesc();
        for (OfferLetter letter : offerLetters) {
            Map<String, Object> doc = new HashMap<>();
            doc.put("id", letter.getId());
            doc.put("type", "OFFER_LETTER");
            doc.put("employeeName", letter.getEmployeeName());
            doc.put("position", letter.getPosition());
            doc.put("generatedBy", letter.getGeneratedBy());
            doc.put("generatedAt", letter.getGeneratedAt());
            doc.put("fileName", letter.getPdfFileName());
            allDocuments.add(doc);
        }

        // Get all appointment letters
        List<AppointmentLetter> appointmentLetters = appointmentLetterRepository.findAllByOrderByGeneratedAtDesc();
        for (AppointmentLetter letter : appointmentLetters) {
            Map<String, Object> doc = new HashMap<>();
            doc.put("id", letter.getId());
            doc.put("type", "APPOINTMENT_LETTER");
            doc.put("employeeName", letter.getEmployeeName());
            doc.put("position", letter.getPosition());
            doc.put("generatedBy", letter.getGeneratedBy());
            doc.put("generatedAt", letter.getGeneratedAt());
            doc.put("fileName", letter.getPdfFileName());
            allDocuments.add(doc);
        }

        // Sort by generated date descending
        allDocuments
                .sort((a, b) -> ((LocalDateTime) b.get("generatedAt")).compareTo((LocalDateTime) a.get("generatedAt")));

        return allDocuments;
    }

    public byte[] getOfferLetterPdf(String id) {
        try {
            OfferLetter letter = offerLetterRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Offer letter not found"));
            byte[] kept = original(letter.getPdfPath());
            return kept != null ? kept : templates.offer(letter, signer(letter.getGeneratedById()));
        } catch (Exception e) {
            throw new RuntimeException("Failed to read offer letter PDF: " + e.getMessage(), e);
        }
    }

    public byte[] getAppointmentLetterPdf(String id) {
        try {
            AppointmentLetter letter = appointmentLetterRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Appointment letter not found"));
            byte[] kept = original(letter.getPdfPath());
            return kept != null ? kept : templates.appointment(letter, signer(letter.getGeneratedById()));
        } catch (Exception e) {
            throw new RuntimeException("Failed to read appointment letter PDF: " + e.getMessage(), e);
        }
    }

    /**
     * Delete a specific document (offer letter or appointment letter)
     */
    public void deleteDocument(String id, String type) throws Exception {
        if ("OFFER_LETTER".equals(type)) {
            if (!offerLetterRepository.existsById(id)) {
                throw new Exception("Offer letter not found");
            }
            offerLetterRepository.deleteById(id);
        } else if ("APPOINTMENT_LETTER".equals(type)) {
            if (!appointmentLetterRepository.existsById(id)) {
                throw new Exception("Appointment letter not found");
            }
            appointmentLetterRepository.deleteById(id);
        } else {
            throw new Exception("Invalid document type");
        }

        auditLogService.logAction(
                "HR", // Assuming HR context as ID isn't passed
                "DOCUMENT_DELETE",
                "DOCUMENT",
                id,
                type + " deleted",
                Map.of("documentType", type),
                null,
                null);
    }

    /**
     * Delete all documents (both offer letters and appointment letters)
     */
    public int deleteAllDocuments() {
        long offerCount = offerLetterRepository.count();
        long appointmentCount = appointmentLetterRepository.count();

        offerLetterRepository.deleteAll();
        appointmentLetterRepository.deleteAll();

        return (int) (offerCount + appointmentCount);
    }

    // Helper method to propagate current user ID for actions like deleteAll from
    // controller
    public void deleteAllDocuments(String userId) {
        int count = deleteAllDocuments();
        auditLogService.logAction(
                userId,
                "DOCUMENT_DELETE_ALL",
                "DOCUMENT",
                "ALL",
                "All documents deleted",
                Map.of("count", count),
                null,
                null);
    }
}
