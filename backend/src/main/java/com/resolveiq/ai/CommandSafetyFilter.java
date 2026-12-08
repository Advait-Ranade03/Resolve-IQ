package com.resolveiq.ai;

import java.util.List;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Last line of defence against a model suggesting something destructive. Nothing is ever executed by
 * this application, but an engineer in a hurry may copy and paste.
 */
@Slf4j
@Component
public class CommandSafetyFilter {

    private static final List<Pattern> DESTRUCTIVE = List.of(
            Pattern.compile("(?i)\\brm\\s+(-\\w+\\s+)*-\\w*[rf]"),
            Pattern.compile("(?i)\\b(drop|truncate)\\s+(table|database|schema)\\b"),
            Pattern.compile("(?i)\\bdelete\\s+from\\s+\\w+\\s*(;|$)"),
            Pattern.compile("(?i)\\bformat\\s+[a-z]:"),
            Pattern.compile("(?i)\\b(mkfs(\\.\\w+)?|diskpart|fdisk)\\b"),
            Pattern.compile("(?i)\\bdd\\s+if="),
            Pattern.compile("(?i)\\b(del|rd|rmdir)\\s+/[sq]"),
            Pattern.compile("(?i)remove-item\\b.*-recurse"),
            Pattern.compile("(?i)\\b(disable|turn off|uninstall)\\s+(the\\s+)?(firewall|antivirus|endpoint protection|defender)"),
            Pattern.compile("(?i)git\\s+push\\s+.*--force"));

    public boolean isSafe(String text) {
        return text == null || DESTRUCTIVE.stream().noneMatch(p -> p.matcher(text).find());
    }

    public List<String> keepSafe(List<String> steps) {
        List<String> safe = steps.stream().filter(this::isSafe).toList();
        if (safe.size() < steps.size()) {
            log.warn("Removed {} potentially destructive step(s) from an AI suggestion", steps.size() - safe.size());
        }
        return safe;
    }
}
