package com.vinay.novaaicall;

import java.util.Locale;

/**
 * Pure, Android-free logic for NOVA AI CALL (Built by Vinay).
 * Kept dependency-free so it can be unit-tested with plain javac/java.
 *
 * Classification is heuristic and honest: results are labelled "suspected"
 * and must never be used to auto-reject a call on an uncertain prediction.
 */
public final class NovaLogic {

    private NovaLogic() { }

    public static final class Classification {
        public final boolean known;
        public final String category;      // personal/delivery/business/spam/promotional/unknown/suspicious/urgent
        public final boolean suspectedSpam;
        public final boolean urgentSuspected;
        public final String reason;

        Classification(boolean known, String category, boolean suspectedSpam,
                       boolean urgentSuspected, String reason) {
            this.known = known;
            this.category = category;
            this.suspectedSpam = suspectedSpam;
            this.urgentSuspected = urgentSuspected;
            this.reason = reason;
        }
    }

    public static String digitsOnly(String number) {
        if (number == null) return "";
        return number.replaceAll("[^0-9]", "");
    }

    /** Last 10 digits, for comparing Indian numbers with/without +91. */
    public static String last10(String number) {
        String d = digitsOnly(number);
        if (d.length() > 10) d = d.substring(d.length() - 10);
        return d;
    }

    public static boolean sameNumber(String a, String b) {
        String x = last10(a);
        String y = last10(b);
        return !x.isEmpty() && x.equals(y);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    /**
     * Classify a caller.
     *
     * @param number       raw phone number (may be empty for withheld numbers)
     * @param contactName  saved contact name, or null/empty when unknown
     * @param recentCalls  how many times this number called recently (last hour)
     */
    public static Classification classify(String number, String contactName, int recentCalls) {
        String name = contactName == null ? "" : contactName.trim();
        boolean known = !name.isEmpty();
        String lowerName = name.toLowerCase(Locale.ROOT);
        String digits = digitsOnly(number);
        boolean urgent = recentCalls >= 3;

        if (known) {
            if (containsAny(lowerName, "delivery", "courier", "amazon", "flipkart",
                    "swiggy", "zomato", "blinkit", "zepto", "dunzo", "porter",
                    "parcel", "postman", "rapido")) {
                return new Classification(true, "delivery", false, urgent,
                        "Saved contact name looks like a delivery contact.");
            }
            if (containsAny(lowerName, "bank", "office", "hospital", "clinic",
                    "school", "college", "service", "support", "company",
                    "store", "shop", "hotel", "salon", "customer care")) {
                return new Classification(true, "business", false, urgent,
                        "Saved contact name looks like a business contact.");
            }
            return new Classification(true, urgent ? "urgent" : "personal", false, urgent,
                    urgent ? "Saved contact called repeatedly - may be urgent."
                            : "Saved contact.");
        }

        // Unknown caller heuristics. All spam results are only "suspected".
        if (digits.isEmpty()) {
            return new Classification(false, "suspicious", true, urgent,
                    "Number withheld or unavailable.");
        }
        String national = digits;
        if (national.startsWith("91") && national.length() == 12) {
            national = national.substring(2);
        }
        if (national.startsWith("140") && national.length() >= 10) {
            return new Classification(false, "promotional", true, urgent,
                    "140-series number is used for telemarketing in India (suspected promotional).");
        }
        if (national.startsWith("1800") || national.startsWith("1860")) {
            return new Classification(false, "business", false, urgent,
                    "Toll-free / service number.");
        }
        if (digits.length() <= 6) {
            return new Classification(false, "promotional", true, urgent,
                    "Short code - usually automated or promotional (suspected).");
        }
        if (isRepeatedPattern(national)) {
            return new Classification(false, "suspicious", true, urgent,
                    "Number pattern looks unusual (suspected spam).");
        }
        if (urgent) {
            return new Classification(false, "urgent", false, true,
                    "Unknown number called repeatedly - may be urgent. Do not ignore.");
        }
        return new Classification(false, "unknown", false, false,
                "Number is not saved in contacts.");
    }

    static boolean isRepeatedPattern(String digits) {
        if (digits.length() < 8) return false;
        int same = 1;
        int maxSame = 1;
        for (int i = 1; i < digits.length(); i++) {
            if (digits.charAt(i) == digits.charAt(i - 1)) {
                same++;
                maxSame = Math.max(maxSame, same);
            } else {
                same = 1;
            }
        }
        return maxSame >= 6;
    }

    public static String defaultTemplate() {
        return "Hello! I'm an AI assistant helping with this call on behalf of "
                + "the phone owner, who is busy right now. Please reply with your "
                + "name, reason for calling, and whether it is urgent. "
                + "I will pass your message to them. Thank you! - NOVA AI CALL";
    }

    /**
     * Build the AI message SMS. Honesty is enforced: if the user's template
     * does not identify the sender as an AI assistant, the honest intro is
     * prepended. OTP / password / banking details are never added.
     */
    public static String buildAiMessage(String template, String ownerName) {
        String text = template == null ? "" : template.trim();
        if (text.isEmpty()) text = defaultTemplate();
        String owner = ownerName == null ? "" : ownerName.trim();
        text = text.replace("{name}", owner.isEmpty() ? "the phone owner" : owner);
        String lower = text.toLowerCase(Locale.ROOT);
        if (!lower.contains("ai assistant")) {
            text = "Hello! I'm an AI assistant helping on behalf of "
                    + (owner.isEmpty() ? "the phone owner" : owner)
                    + ", who is busy right now. " + text;
        }
        if (text.length() > 600) text = text.substring(0, 600).trim();
        return text;
    }

    /** Structured call summary text, shared by UI, notifications and tests. */
    public static String buildSummaryText(String caller, String type, String language,
                                          String status, String summary,
                                          String aiResponse, String result,
                                          String pending, boolean needsResponse) {
        StringBuilder sb = new StringBuilder();
        sb.append("CALL SUMMARY\n");
        sb.append("Caller: ").append(safe(caller, "Unknown")).append('\n');
        sb.append("Call type: ").append(safe(type, "Unknown caller")).append('\n');
        sb.append("Language: ").append(safe(language, "Auto")).append('\n');
        sb.append("Status: ").append(safe(status, "Completed")).append("\n\n");
        sb.append("Summary:\n").append(safe(summary, "-")).append("\n\n");
        sb.append("AI response:\n").append(safe(aiResponse, "-")).append("\n\n");
        sb.append("Result:\n").append(safe(result, "-")).append('\n');
        if (pending != null && !pending.trim().isEmpty()) {
            sb.append("\nPending:\n").append(pending.trim()).append('\n');
        }
        sb.append("\nNeeds your response: ").append(needsResponse ? "Yes" : "No");
        return sb.toString();
    }

    private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    /** Detect a likely language from script / common Kanglish words. */
    public static String detectLanguage(String text) {
        if (text == null || text.trim().isEmpty()) return "English";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u0C80' && c <= '\u0CFF') return "Kannada";
            if (c >= '\u0900' && c <= '\u097F') return "Hindi";
            if (c >= '\u0C00' && c <= '\u0C7F') return "Telugu";
            if (c >= '\u0B80' && c <= '\u0BFF') return "Tamil";
            if (c >= '\u0D00' && c <= '\u0D7F') return "Malayalam";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String[] kanglish = {"iddira", "iddare", "beku", "heli", "helabahuda",
                "sari", "namaskara", "mane", "alli", "iga", "nimge", "enu",
                "swalpa", "maadi", "barthini", "hogi", "illa", "howdu"};
        int hits = 0;
        for (String w : kanglish) {
            if (lower.matches("(?s).*\\b" + w + "\\b.*")) hits++;
        }
        if (hits >= 2) return "Kanglish";
        if (hits == 1 && lower.length() < 60) return "Kanglish";
        return "English";
    }
}
