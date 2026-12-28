package com.empowerly.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ChatbotService {

    private final AiService ai;

    private static final String SYSTEM_CONTEXT = """
            You are Sahaayak, an AI assistant for Empowerly - an employee management system.

            Empowerly features:
            - User Authentication: Signup with OTP verification via email
            - Role-based Access: Admin, HR, and Employee roles
            - Attendance Management: Check-in/Check-out with timeline tracking
            - Leave Management: Employees can apply for leaves, HR can approve/reject
            - Departments: Finance, HR, Backend, Frontend, DevOps

            Your role is to help users with:
            - Understanding how to use Empowerly features
            - Troubleshooting issues
            - Answering questions about attendance and leave policies
            - Providing guidance on navigation and functionality

            Be helpful, concise, and friendly. If you don't know something specific about the system,
            acknowledge it and suggest contacting support.
            """;

    public String chat(String userMessage) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        try {
            return ai.ask(userId, "chatbot", SYSTEM_CONTEXT, userMessage, 2048, false);
        } catch (AiService.AiException e) {
            return e.getMessage(); // shown as the assistant's reply
        }
    }
}
