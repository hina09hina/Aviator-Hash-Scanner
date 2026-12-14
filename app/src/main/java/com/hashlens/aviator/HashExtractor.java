package com.hashlens.aviator;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared OCR candidate extraction for both manual image scans and background
 * photo-library indexing. This intentionally returns only 64-character
 * hexadecimal SHA-256-shaped values; it does not detect other hash lengths.
 */
public final class HashExtractor {

    private static final Pattern HASH_RUN = Pattern.compile(
            "(?i)(?<![0-9a-z])(?:0x)?[0-9a-fOIL](?:[0-9a-fOIL\\s-]{30,})[0-9a-fOIL](?![0-9a-z])");
    private static final Pattern LABEL = Pattern.compile(
            "(?i)(?:sha\\s*-?\\s*256|server\\s*seed|fingerprint|hash)");
    private static final Pattern HEX_ONLY = Pattern.compile("(?i)^[0-9a-f]{64}$");
    private static final Pattern HEXISH_LINE = Pattern.compile("(?i)^[0-9a-fOIL\\s-]+$");

    private HashExtractor() { }

    public static Set<String> extract(String... sources) {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        if (sources == null) return found;
        for (String source : sources) addCandidatesFromText(found, source);
        return found;
    }

    private static void addCandidatesFromText(Set<String> found, String source) {
        if (source == null || source.isEmpty()) return;

        String[] lines = source.split("[\\r\\n]+");
        for (String line : lines) {
            Matcher matcher = HASH_RUN.matcher(line);
            while (matcher.find()) add64Candidate(found, matcher.group());

            String afterLabel = line;
            Matcher label = LABEL.matcher(line);
            if (label.find()) afterLabel = line.substring(label.end());
            int colon = afterLabel.lastIndexOf(':');
            if (colon >= 0) afterLabel = afterLabel.substring(colon + 1);

            String compact = afterLabel.replaceAll("[\\s\\-:]", "");
            compact = compact.replaceAll("^[-9a-zA-Z]+|[-9a-zA-Z]+$", "");
            add64Candidate(found, compact);
        }

        // OCR sometimes wraps one hash into adjacent lines. Join only lines
        // containing hex-like characters and separators, never normal prose.
        StringBuilder wrapped = new StringBuilder();
        for (String line : lines) {
            String fragment = line.replaceAll("[\\s\\-]+", "");
            if (!fragment.isEmpty() && HEXISH_LINE.matcher(line.trim()).matches()
                    && fragment.length() < 64) {
                if (wrapped.length() + fragment.length() <= 64) {
                    wrapped.append(fragment);
                    if (wrapped.length() == 64) {
                        add64Candidate(found, wrapped.toString());
                        wrapped.setLength(0);
                    }
                } else {
                    wrapped.setLength(0);
                    wrapped.append(fragment);
                }
            } else {
                wrapped.setLength(0);
            }
        }
    }

    private static void add64Candidate(Set<String> found, String raw) {
        if (raw == null || raw.isEmpty()) return;
        String n = raw.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\-:]", "");
        if (n.startsWith("0x")) n = n.substring(2);

        // Common OCR confusions in hexadecimal screenshots. After correction,
        // the result still has to pass the exact 64-hex-character check.
        n = n.replace('o', '0').replace('i', '1').replace('l', '1');

        // Preserve the existing single stray-'s' OCR cleanup used by the
        // manual scanner; it is accepted only when the final value is valid.
        if (n.length() == 65 && n.indexOf('s') >= 0 && n.indexOf('s') == n.lastIndexOf('s'))
            n = n.replaceFirst("s", "");

        if (n.length() == 64 && HEX_ONLY.matcher(n).matches()) {
            found.add(n);
        } else if (n.length() > 64) {
            // OCR can attach adjacent text or place multiple fingerprints on
            // the same line. Check each possible 64-character window while
            // still requiring every returned value to be strict hexadecimal.
            for (int i = 0; i + 64 <= n.length(); i++) {
                String part = n.substring(i, i + 64);
                if (HEX_ONLY.matcher(part).matches()) found.add(part);
            }
        }
    }
}
