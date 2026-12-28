package com.empowerly.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Sahaayak. What it knows is in resources/assistant; update those files whenever a page or rule changes. */
@Service
public class ChatbotService {

    private final AiService ai;
    private final String everyone = read("guide.txt");
    private final String staff = read("guide-staff.txt");

    public ChatbotService(AiService ai) throws IOException {
        this.ai = ai;
    }

    public String chat(String userMessage) {
        Authentication who = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = has(who, "ROLE_ADMIN");
        boolean manages = admin || has(who, "ROLE_HR");
        String guide = everyone + (manages ? staff : "") + "\nThe person asking is "
                + (admin ? "an admin." : manages ? "in HR." : "an employee, without access to HR and admin pages.");
        try {
            return ai.ask(who.getName(), "chatbot", guide, userMessage, 1024, false);
        } catch (AiService.AiException e) {
            return e.getMessage(); // shown as the assistant's reply
        }
    }

    private static boolean has(Authentication who, String role) {
        return who.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }

    private static String read(String file) throws IOException {
        return new ClassPathResource("assistant/" + file).getContentAsString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
