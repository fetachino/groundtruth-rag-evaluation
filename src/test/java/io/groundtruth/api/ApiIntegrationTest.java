package io.groundtruth.api;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** REST API tests over a small seeded workspace. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    @TempDir
    static Path root;

    @Autowired
    MockMvc mvc;

    @DynamicPropertySource
    static void workspace(org.springframework.test.context.DynamicPropertyRegistry registry) throws Exception {
        Files.createDirectories(root.resolve("datasets/corpus"));
        Files.writeString(root.resolve("datasets/corpus/docs.jsonl"),
                "{\"id\":\"d1\",\"title\":\"Cache stampede\",\"text\":\"A cache stampede happens when many workers fetch the same data.\"}\n");
        Files.writeString(root.resolve("datasets/starter-dataset.json"), """
                {
                  "formatVersion": "1.0",
                  "datasetId": "api-test-ds",
                  "name": "API test dataset",
                  "description": "small",
                  "corpusRef": "datasets/corpus/docs.jsonl",
                  "review": {"reviewedBy": "test", "reviewedAt": "2026-12-04", "reviewNotes": "", "reviewedCaseCount": 1, "unreviewedCaseCount": 0},
                  "cases": [
                    {"id": "q1", "query": "cache stampede", "difficulty": "EASY", "relevantDocIds": ["d1"],
                     "expectedEvidence": ["stampede"], "expectedCitations": ["d1"], "labelStatus": "REVIEWED", "notes": ""}
                  ]
                }
                """);
        registry.add("groundtruth.root", () -> root.toString());
    }

    @Test
    void datasetEndpointReportsValidation() throws Exception {
        mvc.perform(get("/api/datasets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.datasetId").value("api-test-ds"))
                .andExpect(jsonPath("$.caseCount").value(1))
                .andExpect(jsonPath("$.validationErrors").isEmpty());
    }

    @Test
    void caseListingAndDetail() throws Exception {
        mvc.perform(get("/api/datasets/cases").param("difficulty", "EASY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("q1"))
                .andExpect(jsonPath("$[0].labelStatus").value("REVIEWED"));
        mvc.perform(get("/api/datasets/cases/q1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relevantDocuments[0].id").value("d1"));
    }

    @Test
    void unknownCaseAndDocumentReturn404() throws Exception {
        mvc.perform(get("/api/datasets/cases/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
        mvc.perform(get("/api/datasets/corpus/missing-doc"))
                .andExpect(status().isNotFound());
    }

    @Test
    void runsListIncludesPersistedRuns() throws Exception {
        // Execute a run directly through the runner using the same workspace.
        var ctx = io.groundtruth.cli.CliContext.atRoot(root);
        var dataset = io.groundtruth.dataset.DatasetIo.loadDataset(ctx.datasetFile);
        var corpus = io.groundtruth.dataset.DatasetIo.loadCorpus(ctx.corpusFile);
        var run = new io.groundtruth.runs.EvaluationRunner().run(dataset, corpus, ctx.datasetFile,
                ctx.corpusFile, io.groundtruth.retrieval.RetrievalAdapters.baselineAdapter(), 10,
                new int[]{1, 3, 5, 10}, null);
        ctx.runStore().save(run);

        mvc.perform(get("/api/runs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].runId").value(run.metadata().runId()));
        mvc.perform(get("/api/runs/" + run.metadata().runId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metadata.runId").value(run.metadata().runId()));
        mvc.perform(get("/api/runs/" + run.metadata().runId() + "/cases/q1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.recallAtK").exists());
    }

    @Test
    void unknownRunReturns404() throws Exception {
        mvc.perform(get("/api/runs/does-not-exist"))
                .andExpect(status().isNotFound());
    }

    @Test
    void baselineEndpointReportsPinsAndOverrides() throws Exception {
        mvc.perform(get("/api/baseline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinned").doesNotExist())
                .andExpect(jsonPath("$.overrides").isArray());
    }
}
