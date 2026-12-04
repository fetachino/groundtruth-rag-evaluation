package io.groundtruth.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic text analysis shared by all retrieval adapters.
 *
 * <p>Pipeline: lowercase, split on non-alphanumeric characters, optional stopword
 * removal, optional light suffix stripping. No randomness anywhere, so the same
 * text always yields the same tokens.</p>
 */
public final class TokenStream {

    /** Minimal English stopword list; the tuned configuration enables it. */
    public static final Set<String> STOPWORDS = Set.of(
            "a", "an", "the", "and", "or", "but", "of", "to", "in", "on", "for", "with",
            "is", "are", "was", "were", "be", "been", "it", "this", "that", "i", "you",
            "my", "your", "what", "how", "do", "does", "did", "can", "should", "will",
            "there", "their", "they", "we", "us", "at", "as", "by", "from", "if", "when");

    private TokenStream() {
    }

    public static List<String> tokenize(String text, boolean removeStopwords, boolean stem) {
        if (text == null) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        for (String raw : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (raw.isEmpty()) {
                continue;
            }
            if (removeStopwords && STOPWORDS.contains(raw)) {
                continue;
            }
            tokens.add(stem ? stem(raw) : raw);
        }
        return tokens;
    }

    /**
     * Very small deterministic suffix stripper (not a real stemmer): trims common
     * English plural/verb suffixes so "caches" and "cache" collide. Chosen over a
     * full Porter implementation to keep behavior transparent and explainable.
     */
    public static String stem(String token) {
        if (token.length() <= 3) {
            return token;
        }
        if (token.endsWith("ies") && token.length() > 4) {
            return token.substring(0, token.length() - 3) + "y";
        }
        if (token.endsWith("sses") || token.endsWith("shes") || token.endsWith("ches")) {
            return token.substring(0, token.length() - 2);
        }
        if (token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us")) {
            return token.substring(0, token.length() - 1);
        }
        if (token.endsWith("ing") && token.length() > 5) {
            return token.substring(0, token.length() - 3);
        }
        if (token.endsWith("ed") && token.length() > 4) {
            return token.substring(0, token.length() - 2);
        }
        return token;
    }
}
