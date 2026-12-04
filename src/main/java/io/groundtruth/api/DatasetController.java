package io.groundtruth.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.groundtruth.cli.CliContext;
import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.DatasetIo;
import io.groundtruth.dataset.EvalCase;
import io.groundtruth.dataset.EvalDataset;
import io.groundtruth.dataset.ValidationError;
import io.groundtruth.dataset.DatasetValidator;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Dataset inspection API: metadata, validation status, case list, and per-case detail.
 */
@RestController
@RequestMapping("/api/datasets")
public class DatasetController {

    private final CliContext ctx;

    public DatasetController(CliContext ctx) {
        this.ctx = ctx;
    }

    @GetMapping
    public Map<String, Object> dataset(@RequestParam(defaultValue = "false") boolean validate) throws IOException {
        EvalDataset dataset = ctx.loadDataset();
        Corpus corpus = ctx.loadCorpus();
        List<ValidationError> problems = new DatasetValidator().validate(dataset, corpus);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasetId", dataset.datasetId());
        result.put("name", dataset.name());
        result.put("description", dataset.description());
        result.put("formatVersion", dataset.formatVersion());
        result.put("corpusRef", dataset.corpusRef());
        result.put("corpusSize", corpus.size());
        result.put("review", dataset.review());
        result.put("caseCount", dataset.cases().size());
        result.put("validationErrors", problems.stream().filter(ValidationError::isError).map(Object::toString).toList());
        result.put("validationWarnings", problems.stream().filter(p -> !p.isError()).map(Object::toString).toList());
        if (validate) {
            result.put("valid", problems.stream().noneMatch(ValidationError::isError));
        }
        return result;
    }

    @GetMapping("/cases")
    public List<Map<String, Object>> cases(
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String labelStatus,
            @RequestParam(required = false) String q) throws IOException {
        EvalDataset dataset = ctx.loadDataset();
        List<Map<String, Object>> out = new ArrayList<>();
        for (EvalCase c : dataset.cases()) {
            if (difficulty != null && (c.difficulty() == null || !c.difficulty().name().equalsIgnoreCase(difficulty))) {
                continue;
            }
            if (labelStatus != null && (c.labelStatus() == null || !c.labelStatus().name().equalsIgnoreCase(labelStatus))) {
                continue;
            }
            if (q != null && !c.query().toLowerCase().contains(q.toLowerCase())) {
                continue;
            }
            out.add(caseSummary(c));
        }
        return out;
    }

    @GetMapping("/cases/{caseId}")
    public Map<String, Object> caseDetail(@PathVariable String caseId) throws IOException {
        EvalDataset dataset = ctx.loadDataset();
        Corpus corpus = ctx.loadCorpus();
        EvalCase found = dataset.cases().stream().filter(c -> caseId.equals(c.id())).findFirst()
                .orElseThrow(() -> new ApiException(404, "Unknown case: " + caseId));
        Map<String, Object> detail = new LinkedHashMap<>(caseSummary(found));
        List<Map<String, Object>> docs = new ArrayList<>();
        if (found.relevantDocIds() != null) {
            for (String docId : found.relevantDocIds()) {
                docs.add(docSummary(corpus, docId));
            }
        }
        detail.put("relevantDocuments", docs);
        return detail;
    }

    @GetMapping("/corpus/{docId}")
    public Map<String, Object> document(@PathVariable String docId) throws IOException {
        Corpus corpus = ctx.loadCorpus();
        return corpus.byId(docId)
                .map(d -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", d.id());
                    m.put("title", d.title());
                    m.put("text", d.text());
                    return m;
                })
                .orElseThrow(() -> new ApiException(404, "Unknown document: " + docId));
    }

    static Map<String, Object> caseSummary(EvalCase c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.id());
        m.put("query", c.query());
        m.put("difficulty", c.difficulty());
        m.put("relevantDocIds", c.relevantDocIds() == null ? List.of() : c.relevantDocIds());
        m.put("expectedEvidence", c.expectedEvidence() == null ? List.of() : c.expectedEvidence());
        m.put("expectedCitations", c.expectedCitations() == null ? List.of() : c.expectedCitations());
        m.put("referenceAnswer", c.referenceAnswer());
        m.put("labelStatus", c.labelStatus());
        m.put("notes", c.notes());
        return m;
    }

    static Map<String, Object> docSummary(Corpus corpus, String docId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", docId);
        corpus.byId(docId).ifPresent(d -> m.put("title", d.title()));
        return m;
    }
}
