package com.empowerly.service;

import com.empowerly.model.ContactMessage;
import com.empowerly.repository.ContactMessageRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ContactService {

    @Autowired
    private ContactMessageRepository contactMessageRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private EmailTemplates templates;

    @Value("${contact.admin.email:ishaan.verma36@gmail.com}")
    private String adminEmail;

    public ContactMessage submitContactForm(ContactMessage contactMessage) {
        // Save the contact message to database
        ContactMessage savedMessage = contactMessageRepository.save(contactMessage);

        // Send email to admin
        try {
            String emailSubject = "New Contact Form Submission: " + contactMessage.getSubject();
            String emailBody = templates.contact(contactMessage);

            // sendEmail reports failure by returning false, not by throwing
            savedMessage.setEmailSent(emailService.sendEmail(adminEmail, emailSubject, emailBody));
            contactMessageRepository.save(savedMessage);
        } catch (Exception e) {
            // Log error but don't fail the submission
            System.err.println("Failed to send contact form email: " + e.getMessage());
        }

        return savedMessage;
    }

    public List<ContactMessage> getAllMessages() {
        return contactMessageRepository.findAllByOrderBySubmittedAtDesc();
    }

    public List<ContactMessage> getUnsentMessages() {
        return contactMessageRepository.findByEmailSentFalse();
    }

    public void deleteMessage(String id) {
        contactMessageRepository.deleteById(id);
    }
}
