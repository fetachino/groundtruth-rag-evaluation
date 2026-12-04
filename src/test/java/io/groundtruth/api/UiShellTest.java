package io.groundtruth.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contract tests for the packaged inspection UI.
 *
 * <p>They verify that the single-page shell ships all four views, that the
 * assets are served from the jar, and that the script targets the API routes
 * the controllers expose. They do not execute JavaScript; browser-level
 * behavior is exercised by the captures in docs/screenshots and the demo.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UiShellTest {

    @Autowired
    MockMvc mvc;

    @Test
    void inspectionShellServesEveryViewAndItsAssets() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());

        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(containsString("id=\"view-dataset\"")))
                .andExpect(content().string(containsString("id=\"view-runs\"")))
                .andExpect(content().string(containsString("id=\"view-compare\"")))
                .andExpect(content().string(containsString("id=\"view-baseline\"")))
                .andExpect(content().string(containsString("href=\"/styles.css\"")))
                .andExpect(content().string(containsString("src=\"/app.js\"")));
    }

    @Test
    void scriptAndStylesheetArePackagedAndWiredToTheApi() throws Exception {
        mvc.perform(get("/app.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("javascript")))
                .andExpect(content().string(containsString("/api/datasets")))
                .andExpect(content().string(containsString("/api/datasets/cases")))
                .andExpect(content().string(containsString("/api/runs")))
                .andExpect(content().string(containsString("/api/compare")))
                .andExpect(content().string(containsString("/api/baseline")));

        mvc.perform(get("/styles.css"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("css")))
                .andExpect(content().string(containsString(".view {")));
    }
}