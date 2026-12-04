package io.groundtruth.dataset;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * An immutable corpus of documents addressed by id.
 */
public final class Corpus {

    private final Map<String, CorpusDocument> documents;

    public Corpus(List<CorpusDocument> docs) {
        this.documents = new LinkedHashMap<>();
        for (CorpusDocument doc : docs) {
            if (documents.containsKey(doc.id())) {
                throw new IllegalArgumentException("Duplicate corpus document id: " + doc.id());
            }
            documents.put(doc.id(), doc);
        }
    }

    public Optional<CorpusDocument> byId(String id) {
        return Optional.ofNullable(documents.get(id));
    }

    public CorpusDocument require(String id) {
        CorpusDocument doc = documents.get(id);
        if (doc == null) {
            throw new IllegalArgumentException("Unknown corpus document id: " + id);
        }
        return doc;
    }

    public List<CorpusDocument> all() {
        return List.copyOf(documents.values());
    }

    public int size() {
        return documents.size();
    }
}
