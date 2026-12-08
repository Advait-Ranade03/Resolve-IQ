package com.resolveiq.ai;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Removes personal data and secrets before text leaves for a model, and defuses delimiter spoofing. */
@Component
public class PromptSanitizer {

    private static final int MAX_LENGTH = 6000;
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)\\b(password|passwd|pwd|passcode|secret|api[_-]?key|access[_-]?token|token)\\b(\\s*(?:is|=|:)\\s*)(\\S+)");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+[\\w.~+/=-]{8,}");
    private static final Pattern CARD = Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w.])\\+?\\d{1,3}[ -]?\\(?\\d{3,5}\\)?[ -]\\d{3,4}[ -]?\\d{3,4}(?!\\w|\\.\\d)");
    private static final Pattern DELIMITER = Pattern.compile("(?i)</?\\s*(ticket|question|excerpt)[^>]*>");

    public String clean(String text) {
        if (text == null) {
            return "";
        }
        String result = DELIMITER.matcher(text).replaceAll(" ");
        result = EMAIL.matcher(result).replaceAll("[email]");
        result = BEARER.matcher(result).replaceAll("[secret]");
        result = SECRET.matcher(result).replaceAll("$1$2[secret]");
        result = CARD.matcher(result).replaceAll("[number]");
        result = PHONE.matcher(result).replaceAll("[phone]");
        return result.length() <= MAX_LENGTH ? result : result.substring(0, MAX_LENGTH);
    }
}
