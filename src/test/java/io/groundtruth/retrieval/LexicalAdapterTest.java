package io.groundtruth.retrieval;

import java.util.List;

import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.CorpusDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Adapter behavior: determinism, abstention, ranking, tie handling. */
class LexicalAdapterTest {

    private static final Corpus CORPUS = new Corpus(List.of(
            new CorpusDocument("cach-001", "Cache stampede", "A cache stampede happens when many workers fetch the same data at once. Request coalescing prevents it."),
            new CorpusDocument("cach-002", "HTTP cache headers", "Cache-Control sets max-age and no-store directives for HTTP caching."),
            new CorpusDocument("db-001", "Connection pooling", "A connection pool reuses database connections instead of opening one per request.")));

    @Test
    void isDeterministicAcrossRepeatedCalls() {
        RetrievalAdapter adapter = new LexicalAdapter(RetrievalAdapters.baselineConfig());
        var a = adapter.retrieve(CORPUS, "cache stampede", 10);
        var b = adapter.retrieve(CORPUS, "cache stampede", 10);
        assertEquals(a, b);
    }

    @Test
    void ranksLexicalMatchFirst() {
        var results = new LexicalAdapter(RetrievalAdapters.baselineConfig()).retrieve(CORPUS, "cache stampede", 3);
        assertEquals("cach-001", results.get(0).docId());
    }

    @Test
    void ranksAreContiguousAndStartAtOne() {
        var results = new LexicalAdapter(RetrievalAdapters.baselineConfig()).retrieve(CORPUS, "cache", 3);
        for (int i = 0; i < results.size(); i++) {
            assertEquals(i + 1, results.get(i).rank());
        }
    }

    @Test
    void returnsAtMostTopKResults() {
        var results = new LexicalAdapter(RetrievalAdapters.baselineConfig()).retrieve(CORPUS, "cache", 2);
        assertEquals(2, results.size());
    }

    @Test
    void abstainsOnNoMatchWhenMinScoreSet() {
        // minScore=4.5 removes anything but the strongest matches; a nonsense query should return nothing.
        RetrievalConfig tuned = new RetrievalConfig("test-tuned", 1.2, 0.75, true, true, 0, 0, 4.5);
        var results = new LexicalAdapter(tuned).retrieve(CORPUS, "quantum blockchain frobnicator", 10);
        assertTrue(results.isEmpty(), "expected abstention on nonsense query, got " + results);
    }

    @Test
    void emptyQueryYieldsEmptyResults() {
        var results = new LexicalAdapter(RetrievalAdapters.baselineConfig()).retrieve(CORPUS, "", 5);
        assertTrue(results.isEmpty());
    }

    @Test
    void tieBreaksAreStableByDocId() {
        // Two docs with zero score for a nonsense query (baseline has no minScore) must be
        // ordered deterministically by doc id.
        var results = new LexicalAdapter(RetrievalAdapters.baselineConfig()).retrieve(CORPUS, "zzz unknown term", 10);
        for (int i = 1; i < results.size(); i++) {
            if (results.get(i - 1).score() == results.get(i).score()) {
                assertTrue(results.get(i - 1).docId().compareTo(results.get(i).docId()) < 0);
            }
        }
    }

    @Test
    void allNamedConfigsExistAndAreDistinct() {
        var all = RetrievalAdapters.all();
        assertEquals(3, all.size());
        assertEquals(RetrievalAdapters.BASELINE_NAME, all.get(0).name());
        assertTrue(RetrievalAdapters.byName("bm25-tuned") != null);
        assertTrue(RetrievalAdapters.byName("hybrid-phrase") != null);
        assertTrue(RetrievalAdapters.byName("no-such-config") == null);
    }
}
