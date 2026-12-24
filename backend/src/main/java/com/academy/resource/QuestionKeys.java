package com.academy.resource;

import java.util.Locale;

/** Normalizes question titles so imported and existing questions can be deduplicated reliably. */
public final class QuestionKeys {

    private QuestionKeys() {
    }

    public static String normalizeTitle(String value) {
        if (value == null) return "";
        String text = value.toLowerCase(Locale.ROOT).trim();
        text = text.replaceAll("^(?:q|question|faq)\\s*\\d*\\s*[:.)-]\\s*", "");
        text = text.replaceAll("^\\d+\\s*[.)-]\\s*", "");
        text = text.replaceAll("&[a-z0-9#]+;", " ");
        text = text.replaceAll("[^a-z0-9]+", " ");
        text = text.replaceAll("\\s+", " ").trim();
        return text.length() > 500 ? text.substring(0, 500).trim() : text;
    }
}
