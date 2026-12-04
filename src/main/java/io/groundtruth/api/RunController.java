package io.groundtruth.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.groundtruth.cli.CliContext;
import io.groundtruth.runs.RunResult;
import io.groundtruth.runs.RunStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/runs")
public class RunController {

    private final CliContext ctx;

    public RunController(CliContext ctx) {
        this.ctx = ctx;
    }

    @GetMapping
    public List<Map<String, Object>> list() throws IOException {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var stored : ctx.runStore().list()) {
            RunResult r = stored.result();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("runId", r.metadata().runId());
            m.put("createdAt", r.metadata().createdAt());
            m.put("adapterName", r.metadata().configuration().get("adapterName"));
            m.put("datasetId", r.metadata().datasetId());
            m.put("durationMs", r.metadata().durationMs());
            m.put("consistency", r.metadata().runToRunConsistency());
            m.put("summary", r.summaries());
            out.add(m);
        }
        return out;
    }

    @GetMapping("/{runId}")
    public RunResult get(@PathVariable String runId) throws IOException {
        return ctx.runStore().byId(runId)
                .orElseThrow(() -> new ApiException(404, "Unknown run: " + runId));
    }

    @GetMapping("/{runId}/cases/{caseId}")
    public Map<String, Object> caseDetail(@PathVariable String runId, @PathVariable String caseId) throws IOException {
        RunResult run = ctx.runStore().byId(runId)
                .orElseThrow(() -> new ApiException(404, "Unknown run: " + runId));
        return run.cases().stream().filter(c -> c.caseId().equals(caseId)).findFirst()
                .map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("caseId", c.caseId());
                    m.put("query", c.query());
                    m.put("difficulty", c.difficulty());
                    m.put("ranked", c.ranked());
                    m.put("metrics", c.metricsAtPrimaryCutoff());
                    m.put("evaluations", c.evaluations());
                    return m;
                })
                .orElseThrow(() -> new ApiException(404, "Unknown case: " + caseId));
    }
}
