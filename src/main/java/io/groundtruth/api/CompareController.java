package io.groundtruth.api;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import io.groundtruth.cli.CliContext;
import io.groundtruth.compare.BaselineStore;
import io.groundtruth.runs.RunResult;
import io.groundtruth.runs.RunStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CompareController {

    private final CliContext ctx;

    public CompareController(CliContext ctx) {
        this.ctx = ctx;
    }

    @GetMapping("/api/compare")
    public Map<String, Object> compare(@RequestParam String runA, @RequestParam String runB,
                                       @RequestParam(defaultValue = "0.01") double threshold) throws IOException {
        RunStore store = ctx.runStore();
        RunResult a = store.byId(runA).orElseThrow(() -> new ApiException(404, "Unknown run: " + runA));
        RunResult b = store.byId(runB).orElseThrow(() -> new ApiException(404, "Unknown run: " + runB));
        return toMap(io.groundtruth.compare.RunComparison.compare(a, b, threshold));
    }

    @GetMapping("/api/baseline")
    public Map<String, Object> baseline() throws IOException {
        BaselineStore baselines = ctx.baselineStore();
        Map<String, Object> m = new LinkedHashMap<>();
        baselines.pinned().ifPresent(p -> m.put("pinned", p));
        m.put("overrides", baselines.allOverrides());
        return m;
    }

    static Map<String, Object> toMap(io.groundtruth.compare.RunComparison cmp) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runA", cmp.runAId());
        m.put("runB", cmp.runBId());
        m.put("datasetId", cmp.datasetId());
        m.put("metricDeltas", cmp.metricDeltas());
        m.put("caseDeltas", cmp.caseDeltas());
        return m;
    }
}
