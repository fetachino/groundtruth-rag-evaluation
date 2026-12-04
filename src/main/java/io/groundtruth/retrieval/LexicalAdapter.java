package io.groundtruth.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.CorpusDocument;

/**
 * Deterministic lexical retrieval adapter. Supports three named configurations
 * built through {@link RetrievalAdapters}:
 *
 * <ul>
 *   <li>{@code bm25-default} — plain BM25, no stopwords, no stemming, no title boost.
 *       This is the pinned baseline configuration.</li>
 *   <li>{@code bm25-tuned} — BM25 with stopword removal, light stemming, and a
 *       minimum score below which it abstains (returns no results). Used to test
 *       behavior on unanswerable queries.</li>
 *   <li>{@code hybrid-phrase} — BM25 plus a bonus for query bigrams appearing in
 *       the document and a title-field boost, no abstention.</li>
 * </ul>
 *
 * <p>The adapter is stateless apart from a tiny one-entry index cache keyed by
 * corpus identity, so repeated calls on the same corpus do not rebuild the index.</p>
 */
public final class LexicalAdapter implements RetrievalAdapter {

    private final RetrievalConfig config;
    private Corpus cachedCorpus;
    private List<List<String>> cachedDocTokens;
    private List<String> cachedDocIds;
    private List<String> cachedDocTitles;
    private Map<String, Integer> cachedDocFreqs;
    private double cachedAvgLength;

    public LexicalAdapter(RetrievalConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return config.name();
    }

    public RetrievalConfig config() {
        return config;
    }

    @Override
    public List<RetrievalResult> retrieve(Corpus corpus, String query, int topK) {
        if (corpus != cachedCorpus) {
            buildIndex(corpus);
            cachedCorpus = corpus;
        }
        List<String> queryTokens = TokenStream.tokenize(query, config.useStopwords(), config.useStemming());
        if (queryTokens.isEmpty()) {
            return List.of(); // an empty query matches nothing
        }
        List<RetrievalResult> results = new ArrayList<>();
        int rank = 1;
        for (int i = 0; i < cachedDocIds.size(); i++) {
            double s = bm25Score(i, queryTokens) + bonus(i, queryTokens);
            results.add(new RetrievalResult(cachedDocIds.get(i), s, rank++));
        }
        results.sort(
                Comparator.comparingDouble(RetrievalResult::score).reversed()
                        .thenComparing(RetrievalResult::docId));
        // Re-assign ranks after the deterministic tie-break so ranks are contiguous.
        List<RetrievalResult> out = new ArrayList<>();
        for (int i = 0; i < Math.min(topK, results.size()); i++) {
            RetrievalResult r = results.get(i);
            if (r.score() < config.minScore()) {
                break; // abstain: nothing else clears the threshold either (scores sorted desc)
            }
            out.add(new RetrievalResult(r.docId(), r.score(), i + 1));
        }
        return out;
    }

    private double bm25Score(int docIndex, List<String> queryTokens) {
        Bm25 bm25 = new Bm25(config.k1(), config.b());
        return bm25.score(cachedDocTokens.get(docIndex), queryTokens, cachedDocFreqs,
                cachedDocIds.size(), cachedAvgLength);
    }

    /** Extra evidence beyond bag-of-words: bigram matches and title hits. */
    private double bonus(int docIndex, List<String> queryTokens) {
        List<String> docTokens = cachedDocTokens.get(docIndex);
        double bonus = 0.0;
        if (config.phraseBoost() > 0 && queryTokens.size() >= 2) {
            for (int i = 0; i + 1 < queryTokens.size(); i++) {
                if (containsBigram(docTokens, queryTokens.get(i), queryTokens.get(i + 1))) {
                    bonus += config.phraseBoost();
                }
            }
        }
        if (config.titleBoost() > 0) {
            String titleLower = cachedDocTitles.get(docIndex).toLowerCase(java.util.Locale.ROOT);
            for (String t : new java.util.HashSet<>(queryTokens)) {
                if (TokenStream.tokenize(titleLower, config.useStopwords(), config.useStemming()).contains(t)) {
                    bonus += config.titleBoost();
                }
            }
        }
        return bonus;
    }

    private static boolean containsBigram(List<String> docTokens, String a, String b) {
        for (int i = 0; i + 1 < docTokens.size(); i++) {
            if (docTokens.get(i).equals(a) && docTokens.get(i + 1).equals(b)) {
                return true;
            }
        }
        return false;
    }

    private void buildIndex(Corpus corpus) {
        List<CorpusDocument> docs = corpus.all();
        cachedDocTokens = new ArrayList<>();
        cachedDocIds = new ArrayList<>();
        cachedDocTitles = new ArrayList<>();
        cachedDocFreqs = new HashMap<>();
        double totalLength = 0;
        for (CorpusDocument doc : docs) {
            List<String> tokens = TokenStream.tokenize(doc.fullText(), config.useStopwords(), config.useStemming());
            cachedDocTokens.add(tokens);
            cachedDocIds.add(doc.id());
            cachedDocTitles.add(doc.title());
            totalLength += tokens.size();
            new java.util.HashSet<>(tokens).forEach(t -> cachedDocFreqs.merge(t, 1, Integer::sum));
        }
        cachedAvgLength = docs.isEmpty() ? 1.0 : totalLength / docs.size();
    }
}
