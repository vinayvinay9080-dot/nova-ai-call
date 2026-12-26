import com.vinay.novaaicall.NovaLogic;

/**
 * Plain-Java logic tests for NOVA AI CALL (Built by Vinay).
 * Run: javac -encoding UTF-8 -d /tmp/nova-test android/app/src/main/java/com/vinay/novaaicall/NovaLogic.java tests/NovaLogicTest.java
 *      java -cp /tmp/nova-test NovaLogicTest
 */
public class NovaLogicTest {
    private static int passed = 0;

    private static void check(String name, boolean condition) {
        if (!condition) throw new AssertionError("FAILED: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        // Known vs unknown
        check("saved contact is known personal",
                NovaLogic.classify("+919876543210", "Amma", 0).known
                        && "personal".equals(
                                NovaLogic.classify("+919876543210", "Amma", 0).category));
        check("delivery contact recognised",
                "delivery".equals(NovaLogic.classify(
                        "9876543210", "Amazon Delivery", 0).category));
        check("business contact recognised",
                "business".equals(NovaLogic.classify(
                        "9876543210", "City Hospital", 0).category));
        check("unknown number not spam by default",
                !NovaLogic.classify("9876543210", "", 0).suspectedSpam
                        && "unknown".equals(
                                NovaLogic.classify("9876543210", "", 0).category));

        // Suspected spam heuristics (labelled suspected, never certain)
        check("140 telemarketing suspected promotional",
                NovaLogic.classify("1401234567", "", 0).suspectedSpam);
        check("short code suspected promotional",
                NovaLogic.classify("56789", "", 0).suspectedSpam);
        check("withheld number suspicious",
                "suspicious".equals(NovaLogic.classify("", "", 0).category));
        check("toll-free is business not spam",
                "business".equals(NovaLogic.classify("1800123456", "", 0).category)
                        && !NovaLogic.classify("1800123456", "", 0).suspectedSpam);
        check("repeated unknown calls may be urgent, not spam",
                NovaLogic.classify("9876543210", "", 3).urgentSuspected
                        && !NovaLogic.classify("9876543210", "", 3).suspectedSpam);

        // Number comparison
        check("same number with +91",
                NovaLogic.sameNumber("+91 98765 43210", "9876543210"));
        check("different numbers",
                !NovaLogic.sameNumber("9876543210", "9876543211"));

        // Honest AI message template
        String msg = NovaLogic.buildAiMessage("", "Vinay");
        check("default message identifies AI assistant",
                msg.toLowerCase().contains("ai assistant"));
        String custom = NovaLogic.buildAiMessage("Call me later", "Vinay");
        check("custom template gets honest AI intro prepended",
                custom.toLowerCase().startsWith("hello! i'm an ai assistant"));
        check("template name placeholder replaced",
                NovaLogic.buildAiMessage(
                        "I'm an AI assistant for {name}", "Vinay")
                        .contains("Vinay"));
        check("message never contains OTP request",
                !msg.toLowerCase().contains("otp"));

        // Summary builder
        String summary = NovaLogic.buildSummaryText("Delivery agent",
                "Delivery coordination", "Kannada", "Completed",
                "Needed directions.", "Shared approved instructions.",
                "Delivery coordinated.", "", false);
        check("summary has structured fields",
                summary.contains("CALL SUMMARY")
                        && summary.contains("Caller: Delivery agent")
                        && summary.contains("Needs your response: No"));

        // Language detection
        check("Kannada script detected",
                "Kannada".equals(NovaLogic.detectLanguage("ನಮಸ್ಕಾರ, ಹೇಗಿದ್ದೀರಾ?")));
        check("Kanglish detected",
                "Kanglish".equals(NovaLogic.detectLanguage(
                        "Sir mane alli iddira? Delivery ide")));
        check("English detected",
                "English".equals(NovaLogic.detectLanguage(
                        "Hello, I am calling about my appointment")));
        check("Hindi script detected",
                "Hindi".equals(NovaLogic.detectLanguage("नमस्ते, आप कैसे हैं?")));

        System.out.println("ALL " + passed + " LOGIC TESTS PASSED");
    }
}
