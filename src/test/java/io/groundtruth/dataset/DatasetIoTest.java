package io.groundtruth.dataset;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Dataset/corpus loading and saving round trips. */
class DatasetIoTest {

    @TempDir
    Path temp;

    @Test
    void roundTripsDatasetThroughJson() throws Exception {
        EvalDataset ds = new EvalDataset("1.0", "ds1", "Name", "desc", "corpus.jsonl",
                new EvalDataset.ReviewInfo("reviewer", "2026-12-04", "", 1, 0),
                List.of(new EvalCase("q1", "query text", Difficulty.HARD, List.of("d1", "d2"), null,
                        List.of("evidence phrase"), List.of("d1"), "ref answer",
                        LabelStatus.REVIEWED, "note")));
        Path file = temp.resolve("ds.json");
        DatasetIo.saveDataset(ds, file);
        EvalDataset loaded = DatasetIo.loadDataset(file);
        assertEquals(ds, loaded);
    }

    @Test
    void roundTripsCorpusThroughJsonl() throws Exception {
        Path file = temp.resolve("docs.jsonl");
        Files.writeString(file, "{\"id\":\"d1\",\"title\":\"T\",\"text\":\"body\"}\n"
                + "{\"id\":\"d2\",\"title\":\"T2\",\"text\":\"body2\"}\n\n");
        Corpus corpus = DatasetIo.loadCorpus(file);
        assertEquals(2, corpus.size());
        assertEquals("body2", corpus.require("d2").text());
    }

    @Test
    void rejectsDuplicateCorpusIds() {
        assertThrows(IllegalArgumentException.class, () -> new Corpus(List.of(
                new CorpusDocument("d1", "a", "b"),
                new CorpusDocument("d1", "c", "d"))));
    }

    @Test
    void computesStableContentHash() throws Exception {
        Path a = temp.resolve("a.txt");
        Path b = temp.resolve("b.txt");
        Files.writeString(a, "same");
        Files.writeString(b, "same");
        assertEquals(DatasetIo.sha256(a), DatasetIo.sha256(b));
    }
}
