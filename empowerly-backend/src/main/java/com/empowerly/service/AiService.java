package com.empowerly.service;

import com.empowerly.config.GroqConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;

/** The one place that talks to Groq. Checks the person's daily allowance first and records what was used. */
@Service
@RequiredArgsConstructor
public class AiService {

    /** Its message is safe to show to people; the technical reason goes to the log. */
    public static class AiException extends RuntimeException {
        public AiException(String message) {
            super(message);
        }
    }

    private static final Logger logger = LoggerFactory.getLogger(AiService.class);
    private static final Duration PATIENCE = Duration.ofSeconds(45);

    private final WebClient groqWebClient;
    private final GroqConfig config;
    private final TokenUsageService usage;
    private final ObjectMapper json;

    /**
     * @param system    standing instructions, or null
     * @param maxTokens the longest answer allowed, with room for the model's own thinking
     * @param asJson    true when the answer must be a JSON object; the prompt has to ask for JSON too
     */
    public String ask(String userId, String feature, String system, String prompt, int maxTokens, boolean asJson) {
        if (!usage.canMakeRequest(userId)) {
            throw new AiException("You've used today's AI allowance. It resets tomorrow.");
        }
        ObjectNode body = json.createObjectNode();
        body.put("model", config.getModel());
        ArrayNode messages = body.putArray("messages");
        if (system != null) {
            messages.addObject().put("role", "system").put("content", system);
        }
        messages.addObject().put("role", "user").put("content", prompt);
        body.put("max_completion_tokens", maxTokens);
        if (config.getModel().startsWith("openai/gpt-oss")) {
            // This model thinks before it answers. These answers are simple, so keep that short and leave it out.
            body.put("reasoning_effort", "low");
            body.put("include_reasoning", false);
        }
        if (asJson) {
            body.putObject("response_format").put("type", "json_object");
        }

        JsonNode answer;
        try {
            answer = json.readTree(groqWebClient.post().bodyValue(body).retrieve()
                    .bodyToMono(String.class).block(PATIENCE));
        } catch (WebClientResponseException e) {
            logger.error("Groq refused a {} request to {}: {} {}", feature, config.getModel(),
                    e.getStatusCode().value(), reason(e));
            throw new AiException(e.getStatusCode().value() == 429
                    ? "The AI is busy right now. Try again in a few minutes."
                    : "The AI isn't available right now. Please try again later.");
        } catch (Exception e) {
            logger.error("Could not reach Groq for a {} request", feature, e);
            throw new AiException("The AI took too long to answer. Please try again.");
        }

        JsonNode used = answer.path("usage");
        usage.recordUsage(userId, used.path("prompt_tokens").asInt(), used.path("completion_tokens").asInt(), feature);
        String text = answer.path("choices").path(0).path("message").path("content").asText("").trim();
        if (text.isEmpty()) {
            logger.error("Groq sent an empty {} answer, finish_reason {}", feature,
                    answer.path("choices").path(0).path("finish_reason").asText());
            throw new AiException("The AI didn't finish its answer. Please try again.");
        }
        return text;
    }

    /** Groq's own explanation, without the rest of the reply, which can repeat what someone wrote. */
    private String reason(WebClientResponseException e) {
        try {
            JsonNode error = json.readTree(e.getResponseBodyAsString()).path("error");
            return error.path("code").asText() + ": " + error.path("message").asText();
        } catch (Exception unreadable) {
            return "(no explanation)";
        }
    }
}
