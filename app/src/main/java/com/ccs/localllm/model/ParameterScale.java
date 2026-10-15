package com.ccs.localllm.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the parameter count out of a repository name, e.g. {@code Llama-3.1-8B-GGUF} → 8.
 *
 * <p>This is the only size signal available before opening a repository: the Hub search API
 * returns no file sizes. Naming is a community convention rather than a guarantee, so an
 * unreadable name yields {@link #UNKNOWN} and the caller must not treat that as "too big".
 */
public final class ParameterScale {

    /** Returned when the name carries no recognisable parameter count. */
    public static final double UNKNOWN = 0d;

    /** Mixture-of-experts notation such as {@code 8x7B}: the whole model still has to fit. */
    private static final Pattern MIXTURE = Pattern.compile("(?<![\\d.])(\\d{1,2})\\s*[xX]\\s*(\\d{1,3}(?:\\.\\d)?)\\s*[bB](?![a-zA-Z])");
    private static final Pattern BILLIONS = Pattern.compile("(?<![\\d.])(\\d{1,3}(?:\\.\\d)?)\\s*[bB](?![a-zA-Z])");

    private ParameterScale() {
    }

    /**
     * @return parameter count in billions, or {@link #UNKNOWN}. When several numbers appear
     * (as in {@code 26B-A4B}, where {@code A4B} counts only the active experts) the largest
     * wins, because file size follows the total.
     */
    public static double parseBillions(String name) {
        if (name == null || name.isEmpty()) {
            return UNKNOWN;
        }
        Matcher mixture = MIXTURE.matcher(name);
        if (mixture.find()) {
            return Double.parseDouble(mixture.group(1)) * Double.parseDouble(mixture.group(2));
        }
        double largest = UNKNOWN;
        Matcher billions = BILLIONS.matcher(name);
        while (billions.find()) {
            largest = Math.max(largest, Double.parseDouble(billions.group(1)));
        }
        return largest;
    }

    public static boolean isKnown(double parameterBillions) {
        return parameterBillions > UNKNOWN;
    }
}
