package com.empowerly.service;

import com.empowerly.model.ContactMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the email pages in resources/email. The pictures come from the website, so it must be deployed too.
 * Everything a person typed is escaped, so nobody can put their own links or layout in our emails.
 */
@Component
public class EmailTemplates {

    private static final Pattern SLOT = Pattern.compile("\\{\\{(\\w+)}}");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a", Locale.ENGLISH);

    private final String codePage = read("code.html");
    private final String resetPage = read("reset.html");
    private final String contactPage = read("contact.html");
    private final String art;
    private final int minutes;

    public EmailTemplates(@Value("${email.art.url}") String art, @Value("${otp.expiry.minutes}") int minutes) {
        this.art = art;
        this.minutes = minutes;
    }

    public String code(String fullName, String code) {
        return codeEmail(codePage, "You received this because this address was used to sign up.", fullName, code,
                minutes);
    }

    public String reset(String fullName, String code) {
        return codeEmail(resetPage, "You received this because a password reset was asked for with this address.",
                fullName, code, (int) PasswordResetService.CODE_LIFE.toMinutes());
    }

    private String codeEmail(String page, String footer, String fullName, String code, int life) {
        Map<String, String> slots = shared(footer);
        slots.put("name", text(firstName(fullName)));
        slots.put("code", text(code));
        slots.put("minutes", String.valueOf(life));
        for (int i = 0; i < code.length(); i++) {
            slots.put("d" + (i + 1), text(code.substring(i, i + 1)));
        }
        return fill(page, slots);
    }

    public String contact(ContactMessage message) {
        Map<String, String> slots = shared("Sent by the contact form on the Empowerly website.");
        slots.put("name", text(message.getName()));
        slots.put("email", text(message.getEmail()));
        slots.put("emailLink", link(message.getEmail()));
        slots.put("subject", text(message.getSubject()));
        slots.put("replySubject", link("Re: " + (message.getSubject() == null ? "" : message.getSubject())));
        slots.put("message", text(message.getMessage()).replaceAll("\\R", "<br>"));
        slots.put("sent", message.getSubmittedAt() == null ? "" : WHEN.format(message.getSubmittedAt()));
        return fill(contactPage, slots);
    }

    private Map<String, String> shared(String footer) {
        Map<String, String> slots = new HashMap<>();
        slots.put("art", art);
        slots.put("year", String.valueOf(Year.now().getValue()));
        slots.put("footer", footer);
        return slots;
    }

    private static String firstName(String fullName) {
        String first = fullName == null ? "" : fullName.trim().split("\\s+")[0];
        return first.isEmpty() || first.length() > 30 ? "Hello" : first;
    }

    private static String text(String typed) {
        return typed == null ? "" : HtmlUtils.htmlEscape(typed, "UTF-8");
    }

    private static String link(String typed) {
        return typed == null ? "" : UriUtils.encode(typed, StandardCharsets.UTF_8);
    }

    // One pass, so a slot name typed by a person is never filled in
    private static String fill(String page, Map<String, String> slots) {
        return SLOT.matcher(page)
                .replaceAll(slot -> Matcher.quoteReplacement(slots.getOrDefault(slot.group(1), "")));
    }

    private static String read(String file) {
        try {
            return new ClassPathResource("email/" + file).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
