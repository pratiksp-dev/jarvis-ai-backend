package com.jarvis.memory.service;

import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Prevents storing passwords, API keys, private keys, or bearer tokens inside persistent memories.
 */
@Component
public class SecretRedactionGuard {

    private static final List<Pattern> SECRET_PATTERNS = List.of(
            Pattern.compile("AIza[0-9A-Za-z_-]{20,}"),
            Pattern.compile("AQ\\.Ab[0-9A-Za-z_-]{20,}"),
            Pattern.compile("sk-[0-9A-Za-z_-]{16,}"),
            Pattern.compile("ghp_[0-9A-Za-z]{20,}"),
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("(?i)\\b(password|passcode|api[_\\s-]?key|secret[_\\s-]?key|access[_\\s-]?token|bearer)\\s*[:=]\\s*\\S+")
    );

    public void assertNoSecrets(String content) {
        if (content == null) {
            return;
        }
        for (Pattern pattern : SECRET_PATTERNS) {
            if (pattern.matcher(content).find()) {
                throw new IllegalArgumentException(
                        "Cannot store passwords, API keys, or authentication secrets in memory."
                );
            }
        }
    }
}
