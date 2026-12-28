package com.empowerly.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.List;
import java.util.Map;

@Service
public class EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);
    private static final String BREVO_API_URL = "https://api.brevo.com/v3/smtp/email";

    private final EmailTemplates templates;

    public EmailService(EmailTemplates templates) {
        this.templates = templates;
    }

    @Value("${brevo.api.key}")
    private String brevoApiKey;

    @Value("${brevo.from.email}")
    private String fromEmail;

    @Value("${brevo.from.name}")
    private String fromName;

    public boolean sendOTPEmail(String toEmail, String otpCode, String userName) {
        String subject = "Your Empowerly code";
        String htmlContent = templates.code(userName, otpCode);
        return sendEmail(toEmail, subject, htmlContent);
    }

    public boolean sendResetEmail(String toEmail, String code, String userName) {
        return sendEmail(toEmail, "Reset your Empowerly password", templates.reset(userName, code));
    }

    public boolean sendEmail(String toEmail, String subject, String htmlContent) {
        try {
            Map<String, Object> body = Map.of(
                    "sender", Map.of("email", fromEmail, "name", fromName),
                    "to", List.of(Map.of("email", toEmail)),
                    "subject", subject,
                    "htmlContent", htmlContent);

            WebClient.create()
                    .post()
                    .uri(BREVO_API_URL)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .header("api-key", brevoApiKey)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            logger.info("Email sent successfully to: {}", toEmail);
            return true;

        } catch (WebClientResponseException ex) {
            logger.error("Failed to send email to: {}. Status: {}, Body: {}",
                    toEmail, ex.getStatusCode(), ex.getResponseBodyAsString());
            return false;
        } catch (Exception ex) {
            logger.error("Error sending email to: {}", toEmail, ex);
            return false;
        }
    }
}
