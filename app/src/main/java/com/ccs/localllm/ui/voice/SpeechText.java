package com.ccs.localllm.ui.voice;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Prepares a formatted answer for being read aloud.
 *
 * <p>Android's regular expressions, unlike the desktop ones, reject an unescaped closing brace.
 */
final class SpeechText {

    private static final Pattern CODE_BLOCK = Pattern.compile("```.*?(```|$)", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final Pattern HTML = Pattern.compile("</?[a-zA-Z][^>\\n]*>");
    private static final Pattern TABLE_RULE = Pattern.compile("(?m)^[\\s|:-]*-{3,}[\\s|:-]*$");
    private static final Pattern TABLE_EDGE = Pattern.compile("(?m)^[ \\t]*\\|[ \\t]*|[ \\t]*\\|[ \\t]*$");
    private static final Pattern TABLE_CELL = Pattern.compile("[ \\t]*\\|[ \\t]*");
    private static final Pattern LINE_PREFIX =
            Pattern.compile("(?m)^\\s*(#{1,6}\\s+|>\\s?|[-*+]\\s+(\\[[ xX]\\]\\s+)?)");
    private static final Pattern EMPHASIS = Pattern.compile("\\*\\*|__|~~|`|(?<!\\w)[*_]|[*_](?!\\w)");
    private static final Pattern FRACTION =
            Pattern.compile("\\\\[dt]?frac\\{([^\\{\\}]*)\\}\\{([^\\{\\}]*)\\}");
    private static final Pattern LATEX_WRAPPER =
            Pattern.compile("\\\\(text|mathrm|mathbf|operatorname|left|right|displaystyle)\\b");
    private static final Pattern LATEX_COMMAND = Pattern.compile("\\\\([a-zA-Z]+)");
    private static final Pattern BLANK_LINES = Pattern.compile("\\s*\\n\\s*");

    private static final String SENTENCE_ENDS = ".!?…。！？";

    private SpeechText() {
    }

    /** Drops what makes no sense to hear: code, addresses, markup and LaTeX syntax. */
    static String plain(String markdown) {
        String text = CODE_BLOCK.matcher(markdown).replaceAll("\n");
        text = LINK.matcher(text).replaceAll("$1");
        text = URL.matcher(text).replaceAll("");
        text = HTML.matcher(text).replaceAll("");
        text = TABLE_RULE.matcher(text).replaceAll("");
        text = LINE_PREFIX.matcher(text).replaceAll("");
        text = plainMath(text);
        text = EMPHASIS.matcher(text).replaceAll("");
        text = TABLE_EDGE.matcher(text).replaceAll("");
        text = TABLE_CELL.matcher(text).replaceAll(", ");
        return BLANK_LINES.matcher(text).replaceAll("\n").trim();
    }

    private static String plainMath(String text) {
        if (text.indexOf('$') < 0 && text.indexOf('\\') < 0) {
            return text;
        }
        String math = FRACTION.matcher(text).replaceAll("$1 / $2");
        math = LATEX_WRAPPER.matcher(math).replaceAll("");
        math = math.replace("\\cdot", "×").replace("\\times", "×").replace("\\sqrt", "√")
                .replace("\\leq", "≤").replace("\\geq", "≥").replace("\\neq", "≠")
                .replace("\\approx", "≈").replace("\\pm", "±");
        math = LATEX_COMMAND.matcher(math).replaceAll("$1");
        return math.replaceAll("[$\\{\\}\\\\]", "");
    }

    /**
     * How much of a growing text can already be spoken: up to the last finished sentence or
     * line that is not inside a code block.
     */
    static int speakableLength(String growing) {
        int end = growing.length();
        int fences = 0;
        int lastFence = -1;
        for (int at = growing.indexOf("```"); at >= 0; at = growing.indexOf("```", at + 3)) {
            fences++;
            lastFence = at;
        }
        if (fences % 2 == 1) {
            end = lastFence;
        }
        for (int i = end - 1; i > 0; i--) {
            boolean lineEnd = growing.charAt(i) == '\n';
            // The space after it tells a full stop from the point in "3.5".
            boolean sentenceEnd = Character.isWhitespace(growing.charAt(i))
                    && SENTENCE_ENDS.indexOf(growing.charAt(i - 1)) >= 0
                    && !isListNumber(growing, i - 1);
            if (lineEnd || sentenceEnd) {
                return i + 1;
            }
        }
        return 0;
    }

    /** The dot of "1. First item". */
    private static boolean isListNumber(String text, int dot) {
        int i = dot - 1;
        while (i >= 0 && Character.isDigit(text.charAt(i))) {
            i--;
        }
        return i < dot - 1 && text.charAt(dot) == '.' && (i < 0 || text.charAt(i) == '\n');
    }

    /** Splits text into pieces a speech engine accepts, preferably between sentences. */
    static List<String> chunks(String text, int maxLength) {
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + maxLength);
            if (end < text.length()) {
                int sentence = speakableLength(text.substring(start, end));
                int space = text.lastIndexOf(' ', end - 1);
                if (sentence > 0) {
                    end = start + sentence;
                } else if (space > start) {
                    end = space + 1;
                }
            }
            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            start = end;
        }
        return chunks;
    }

    /**
     * Language code for letters that belong to one language only, or an empty string. General
     * language detection regularly takes a short Ukrainian phrase for Russian.
     */
    static String languageOfDistinctLetters(String text) {
        for (int i = 0; i < text.length(); i++) {
            char letter = Character.toLowerCase(text.charAt(i));
            if ("іїєґ".indexOf(letter) >= 0) {
                return "uk";
            }
            if ("ыэъё".indexOf(letter) >= 0) {
                return "ru";
            }
        }
        return "";
    }
}
