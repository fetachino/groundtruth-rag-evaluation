package io.groundtruth.dataset;

/**
 * A document in the evaluation corpus.
 */
public record CorpusDocument(String id, String title, String text) {

    public String fullText() {
        return title + "\n" + text;
    }
}
