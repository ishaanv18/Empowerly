package com.empowerly.service;

import com.empowerly.model.CourseRecommendation;
import com.empowerly.model.SkillSuggestion;
import com.empowerly.model.User;
import com.empowerly.repository.SkillSuggestionRepository;
import com.empowerly.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SkillDevelopmentService {

    private static final Logger logger = LoggerFactory.getLogger(SkillDevelopmentService.class);

    private final SkillSuggestionRepository skillSuggestionRepository;
    private final UserRepository userRepository;
    private final AiService ai;
    private final ObjectMapper objectMapper;

    /**
     * Generate personalized skill suggestions using Groq AI
     */
    public SkillSuggestion generateSkillSuggestions(String userId) throws Exception {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new Exception("User not found"));

        String aiText = ai.ask(userId, "skills", null, createSkillPrompt(user), 4096, true);
        SkillSuggestion suggestion = parseAIResponse(aiText, user);
        suggestion.setGeneratedAt(LocalDateTime.now());

        return skillSuggestionRepository.save(suggestion);
    }

    /**
     * Get user's skill suggestions
     */
    public List<SkillSuggestion> getMySkillSuggestions(String userId) {
        return skillSuggestionRepository.findByUserIdOrderByGeneratedAtDesc(userId);
    }

    /**
     * Get active skill suggestion
     */
    public Optional<SkillSuggestion> getActiveSkillSuggestion(String userId) {
        return skillSuggestionRepository.findFirstByUserIdAndStatusOrderByGeneratedAtDesc(userId, "ACTIVE");
    }

    /**
     * Mark skill as completed
     */
    public SkillSuggestion markSkillCompleted(String userId, String skill) throws Exception {
        SkillSuggestion suggestion = skillSuggestionRepository
                .findFirstByUserIdAndStatusOrderByGeneratedAtDesc(userId, "ACTIVE")
                .orElseThrow(() -> new Exception("No active skill suggestion found"));

        if (!suggestion.getCompletedSkills().contains(skill)) {
            suggestion.getCompletedSkills().add(skill);
        }

        // If all skills completed, mark as COMPLETED
        if (suggestion.getCompletedSkills().size() >= suggestion.getSuggestedSkills().size()) {
            suggestion.setStatus("COMPLETED");
        }

        return skillSuggestionRepository.save(suggestion);
    }

    /**
     * Create AI prompt for skill suggestions
     */
    private String createSkillPrompt(User user) {
        String role = user.getRole() != null ? user.getRole().toString() : "Employee";
        String department = user.getDepartment() != null ? user.getDepartment().toString() : "General";

        return String.format(
                """
                        You are a career development AI assistant. Analyze this employee profile and provide personalized skill development recommendations.

                        Employee Profile:
                        - Name: %s
                        - Role: %s
                        - Department: %s

                        Please provide:
                        1. 5-7 relevant skills this employee should develop based on their role and department
                        2. For each skill, recommend 2-3 FREE online courses from platforms like Coursera, edX, YouTube, freeCodeCamp, Khan Academy, or Udacity

                        Format your response as JSON with this exact structure:
                        {
                          "skills": ["skill1", "skill2", ...],
                          "courses": [
                            {
                              "title": "Course Title",
                              "platform": "Platform Name",
                              "url": "https://...",
                              "description": "Brief description",
                              "duration": "X hours/weeks",
                              "level": "Beginner/Intermediate/Advanced"
                            }
                          ]
                        }

                        IMPORTANT: Return ONLY the JSON object, no additional text or markdown formatting.
                        """,
                user.getName(),
                role,
                department);
    }

    /**
     * Parse AI response and create SkillSuggestion
     */
    private SkillSuggestion parseAIResponse(String aiText, User user) {
        try {
            // Clean up the text (remove markdown code blocks if present)
            aiText = aiText.replaceAll("```json\\n?", "").replaceAll("```\\n?", "").trim();

            // Parse the actual skill data
            JsonNode skillData = objectMapper.readTree(aiText);

            SkillSuggestion suggestion = new SkillSuggestion();
            suggestion.setUserId(user.getId());
            suggestion.setUserName(user.getName());
            suggestion.setUserRole(user.getRole() != null ? user.getRole().toString() : "Employee");
            suggestion.setDepartment(user.getDepartment() != null ? user.getDepartment().toString() : "General");

            // Parse skills
            List<String> skills = new ArrayList<>();
            JsonNode skillsArray = skillData.get("skills");
            if (skillsArray != null && skillsArray.isArray()) {
                for (JsonNode skillNode : skillsArray) {
                    skills.add(skillNode.asText());
                }
            }
            if (skills.isEmpty()) {
                throw new IllegalStateException("no skills in the answer");
            }
            suggestion.setSuggestedSkills(skills);

            // Parse courses
            List<CourseRecommendation> courses = new ArrayList<>();
            JsonNode coursesArray = skillData.get("courses");
            if (coursesArray != null && coursesArray.isArray()) {
                for (JsonNode courseNode : coursesArray) {
                    CourseRecommendation course = new CourseRecommendation();
                    course.setTitle(courseNode.path("title").asText());
                    course.setPlatform(courseNode.path("platform").asText());
                    course.setUrl(courseNode.path("url").asText());
                    course.setDescription(courseNode.path("description").asText());
                    course.setDuration(courseNode.path("duration").asText());
                    course.setLevel(courseNode.path("level").asText());
                    courses.add(course);
                }
            }
            suggestion.setRecommendedCourses(courses);

            return suggestion;
        } catch (Exception e) {
            logger.error("Unreadable skill plan from the AI", e);
            throw new AiService.AiException("The AI's answer couldn't be read. Please try again.");
        }
    }
}
