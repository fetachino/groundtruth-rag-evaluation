package io.groundtruth.api;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end smoke test of the inspection UI in a real headless Chromium.
 *
 * <p>This is intentionally opt-in ({@code -Dui.tests=true}) so an ordinary
 * {@code mvn test} needs no browser. It boots the real application on a random
 * port against the repository workspace and exercises the paths a reviewer
 * uses: browse and filter the dataset, open a case, list runs, open a run,
 * compare two runs, and read the pinned baseline. It proves that the static
 * shell, the JavaScript, the REST API, and the committed artifacts work
 * together; it is not a cross-browser matrix.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfSystemProperty(named = "ui.tests", matches = "true")
class UiBrowserTest {

    @LocalServerPort
    int port;

    private static WebDriver driver;
    private static WebDriverWait wait;

    @BeforeAll
    static void launchChromium() {
        ChromeOptions options = new ChromeOptions();
        options.addArguments(
                "--headless=new",
                "--disable-gpu",
                "--no-sandbox",
                "--window-size=1280,800");
        driver = new ChromeDriver(options);
        wait = new WebDriverWait(driver, Duration.ofSeconds(20));
    }

    @AfterAll
    static void quitChromium() {
        if (driver != null) {
            driver.quit();
        }
    }

    @BeforeEach
    void openApp() {
        driver.get("http://localhost:" + port + "/");
    }

    @Test
    void datasetViewRendersStatsFiltersAndCaseDetail() {
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector("#dataset-meta .card")));
        assertThat(driver.findElements(By.cssSelector("#dataset-meta .card"))).hasSize(5);
        String meta = driver.findElement(By.id("dataset-meta")).getText();
        assertThat(meta).contains("101").contains("120").contains("valid");

        wait.until(d -> d.findElements(By.cssSelector("#cases-table tbody tr")).size() == 101);
        assertThat(driver.findElement(By.cssSelector("#cases-table tbody tr")).getText()).contains("q001");

        new Select(driver.findElement(By.id("case-difficulty"))).selectByVisibleText("UNANSWERABLE");
        wait.until(d -> d.findElements(By.cssSelector("#cases-table tbody tr")).size() == 12);
        List<WebElement> rows = driver.findElements(By.cssSelector("#cases-table tbody tr"));
        assertThat(rows).allSatisfy(row -> assertThat(row.getText().toLowerCase()).contains("unanswerable"));

        rows.get(0).click();
        wait.until(d -> d.findElement(By.id("drawer-content")).getText()
                .toLowerCase().contains("expected evidence phrases"));
        String drawer = driver.findElement(By.id("drawer-content")).getText().toLowerCase();
        assertThat(drawer).contains("relevant documents").contains("label status");
    }

    @Test
    void runsCompareAndBaselineViewsWorkEndToEnd() {
        driver.findElement(By.cssSelector("nav button[data-view=\"runs\"]")).click();
        wait.until(d -> d.findElements(By.cssSelector("#runs-table tbody tr")).size() >= 5);

        driver.findElement(By.cssSelector("#runs-table tbody tr")).click();
        wait.until(d -> d.findElement(By.id("drawer-content")).getText()
                .toLowerCase().contains("run-to-run consistency"));
        String run = driver.findElement(By.id("drawer-content")).getText().toLowerCase();
        assertThat(run).contains("recall@10").contains("evidence coverage").contains("worst cases");
        driver.findElement(By.id("drawer-close")).click();

        driver.findElement(By.cssSelector("nav button[data-view=\"compare\"]")).click();
        wait.until(d -> new Select(d.findElement(By.id("cmp-a"))).getOptions().size() >= 2);
        Select a = new Select(driver.findElement(By.id("cmp-a")));
        Select b = new Select(driver.findElement(By.id("cmp-b")));
        assertThat(a.getFirstSelectedOption().getAttribute("value"))
                .isNotEqualTo(b.getFirstSelectedOption().getAttribute("value"));
        driver.findElement(By.id("cmp-go")).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector("#compare-result .banner")));
        String banner = driver.findElement(By.cssSelector("#compare-result .banner")).getText();
        assertThat(banner.toLowerCase()).containsAnyOf("regression", "threshold");
        assertThat(driver.findElements(By.cssSelector("#compare-result .delta-table tbody tr")))
                .hasSizeGreaterThanOrEqualTo(4);

        driver.findElement(By.cssSelector("nav button[data-view=\"baseline\"]")).click();
        wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.cssSelector("#baseline-info .cards")));
        String baseline = driver.findElement(By.id("baseline-info")).getText().toLowerCase();
        assertThat(baseline).contains("pinned baseline run").contains("starter-retrieval-v1")
                .containsPattern("\\b[0-9a-f]{8}\\b");
    }
}
