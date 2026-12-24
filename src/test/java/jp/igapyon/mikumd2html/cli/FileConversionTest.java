package jp.igapyon.mikumd2html.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jp.igapyon.mikumd2html.core.AssetAccessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FileConversionTest {
    @TempDir Path temp;

    @Test void preservesDestinationCreatedImmediatelyBeforeNoForceCommit() throws Exception {
        for (boolean competeForReport : new boolean[] {false, true}) {
            String suffix = competeForReport ? "-report" : "-html";
            Path input = Files.write(temp.resolve("article" + suffix + ".md"),
                    "# Article\n".getBytes(StandardCharsets.UTF_8));
            Path output = temp.resolve("article" + suffix + ".html");
            Path report = temp.resolve("report" + suffix + ".json");
            Path competitor = temp.toRealPath().resolve((competeForReport ? report : output).getFileName());
            byte[] original = "written by another process".getBytes(StandardCharsets.UTF_8);
            List<Path> stages = new ArrayList<>();
            FileConversion.OutputFileOperations operations = new FileConversion.OutputFileOperations() {
                @Override public Path stage(Path target, byte[] bytes, String code) {
                    Path staged = FileConversion.FILE_OPERATIONS.stage(target, bytes, code);
                    stages.add(staged);
                    return staged;
                }
                @Override public void commit(Path staged, Path target, boolean force, String code) {
                    if (target.equals(competitor)) {
                        try { Files.write(target, original, java.nio.file.StandardOpenOption.CREATE_NEW); }
                        catch (java.io.IOException ex) { throw new AssertionError(ex); }
                    }
                    FileConversion.FILE_OPERATIONS.commit(staged, target, force, code);
                }
                @Override public void cleanup(Path staged) { FileConversion.FILE_OPERATIONS.cleanup(staged); }
            };
            ByteArrayOutputStream stdout = new ByteArrayOutputStream();
            ByteArrayOutputStream stderr = new ByteArrayOutputStream();
            assertEquals(1, FileConversion.run(options(input, output, report), stream(stdout), stream(stderr), operations));
            assertArrayEquals(original, Files.readAllBytes(competitor));
            assertEquals(0, stdout.size());
            String diagnostics = new String(stderr.toByteArray(), StandardCharsets.UTF_8);
            if (competeForReport) {
                assertTrue(diagnostics.contains("E_REPORT_WRITE"));
                assertTrue(diagnostics.contains("JSON report destination was created while the conversion was running."));
                assertTrue(new String(Files.readAllBytes(output), StandardCharsets.UTF_8).contains("<h1"));
            } else {
                assertTrue(diagnostics.contains("E_OUTPUT_EXISTS"));
                assertTrue(diagnostics.contains("HTML destination was created while the conversion was running."));
                assertTrue(new String(Files.readAllBytes(report), StandardCharsets.UTF_8).contains("\"success\": false"));
            }
            for (Path staged : stages) assertFalse(Files.exists(staged));
        }
    }

    @Test void reportStageFailureDoesNotPublishHtmlAndWritesFailureReport() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("article.html");
        Path report = temp.resolve("report.json");
        Files.write(input, "# Article\n\nBody\n".getBytes(StandardCharsets.UTF_8));
        List<Path> staged = new ArrayList<Path>();
        FileConversion.OutputFileOperations operations = new FileConversion.OutputFileOperations() {
            @Override public Path stage(Path target, byte[] bytes, String code) {
                if ("E_REPORT_WRITE".equals(code)) throw new AssetAccessException(code, "simulated report staging failure");
                Path path = stageBytes(target, bytes);
                staged.add(path);
                return path;
            }
            @Override public void commit(Path stage, Path target, boolean force, String code) {
                throw new AssertionError("No output should be committed after report staging failed");
            }
            @Override public void cleanup(Path stage) { delete(stage); }
        };

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exit = FileConversion.run(options(input, output, report), stream(stdout), stream(stderr), operations);

        assertEquals(1, exit);
        assertFalse(Files.exists(output));
        assertTrue(Files.exists(report));
        assertTrue(new String(reportBytes(report), StandardCharsets.UTF_8).contains("\"success\": false"));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("E_REPORT_WRITE"));
        assertEquals("", new String(stdout.toByteArray(), StandardCharsets.UTF_8));
        for (Path path : staged) assertFalse(Files.exists(path), "staging file should be cleaned");
    }

    @Test void reportCommitFailureKeepsHtmlButSuppressesSuccessSummary() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("article.html");
        Path report = temp.resolve("report.json");
        Files.write(input, "# Article\n\nBody\n".getBytes(StandardCharsets.UTF_8));
        FileConversion.OutputFileOperations operations = new FileConversion.OutputFileOperations() {
            @Override public Path stage(Path target, byte[] bytes, String code) { return stageBytes(target, bytes); }
            @Override public void commit(Path stage, Path target, boolean force, String code) {
                if ("E_REPORT_WRITE".equals(code)) throw new AssetAccessException(code, "simulated report commit failure");
                try { Files.move(stage, target); }
                catch (Exception ex) { throw new AssertionError(ex); }
            }
            @Override public void cleanup(Path stage) { delete(stage); }
        };

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exit = FileConversion.run(options(input, output, report), stream(stdout), stream(stderr), operations);

        assertEquals(1, exit);
        assertTrue(Files.exists(output));
        assertFalse(Files.exists(report));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("HTML was saved"));
        assertEquals("", new String(stdout.toByteArray(), StandardCharsets.UTF_8));
    }

    @Test void reportUsesNodeSchemaTwoAndIncludesMetadataAndDiagnosticDetails() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("article.html");
        Path report = temp.resolve("report.json");
        Files.write(input, ("---\ntitle: Report title\ndescription: Report description\nlang: true\n---\n# Article\n")
                .getBytes(StandardCharsets.UTF_8));

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exit = FileConversion.run(options(input, output, report), stream(stdout), stream(stderr));
        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);

        assertEquals(0, exit);
        assertTrue(json.contains("\"schemaVersion\": \"2\""));
        assertTrue(json.contains("\"imageMode\": \"reference\""));
        assertTrue(json.contains("\"description\": \"Report description\""));
        assertTrue(json.contains("\"details\":{\"field\":\"lang\"}"));
    }

    @Test void missingInputReportOmitsUnknownByteCount() throws Exception {
        Path input = temp.resolve("missing.md");
        Path output = temp.resolve("article.html");
        Path report = temp.resolve("report.json");

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exit = FileConversion.run(options(input, output, report), stream(stdout), stream(stderr));
        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);

        assertEquals(1, exit);
        assertTrue(json.contains("\"input\": {\"path\": \"" + jsonPath(input) + "\"}"));
        assertFalse(json.contains("\"bytes\": 0"));
        assertTrue(json.contains("\"code\":\"E_INPUT_READ\""));
    }

    @Test void internalStageFailureReturnsThreeAndWritesFailureReport() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("article.html");
        Path report = temp.resolve("report.json");
        Files.write(input, "# Article\n".getBytes(StandardCharsets.UTF_8));
        FileConversion.OutputFileOperations operations = new FileConversion.OutputFileOperations() {
            @Override public Path stage(Path target, byte[] bytes, String code) { throw new IllegalStateException("injected failure"); }
            @Override public void commit(Path stage, Path target, boolean force, String code) { throw new AssertionError(); }
            @Override public void cleanup(Path stage) { }
        };

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exit = FileConversion.run(options(input, output, report), stream(stdout), stream(stderr), operations);
        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);

        assertEquals(3, exit);
        assertTrue(json.contains("\"success\": false"));
        assertTrue(json.contains("\"exitCode\": 3"));
        assertTrue(json.contains("\"code\":\"E_INTERNAL\""));
        assertFalse(Files.exists(output));
        assertEquals("", new String(stdout.toByteArray(), StandardCharsets.UTF_8));
    }

    @Test void invalidFrontMatterScanPreventsFailureReportFromOverwritingReferencedImage() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("article.html");
        Path report = temp.resolve("report.json");
        byte[] originalImage = new byte[] { 11, 22, 33, 44 };
        Files.write(report, originalImage);
        Files.write(input, ("---\ntitle: first\ntitle: duplicate\n---\n![image](report.json)\n")
                .getBytes(StandardCharsets.UTF_8));

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        CliOptions forced = new CliOptions(input, output, null, null, null, false,
                16L * 1_048_576L, report, true, "reference");
        int exit = FileConversion.run(forced, stream(stdout), stream(stderr));

        assertEquals(1, exit);
        assertArrayEquals(originalImage, Files.readAllBytes(report));
        assertFalse(Files.exists(output));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("E_OUTPUT_COLLISION"));
    }

    @Test void forceCannotReplaceAnImageUsedAsHtmlOutput() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("asset.png");
        byte[] originalImage = new byte[] { 21, 22, 23, 24 };
        Files.write(output, originalImage);
        Files.write(input, "![image](asset.png)\n".getBytes(StandardCharsets.UTF_8));

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        CliOptions forced = new CliOptions(input, output, null, null, null, false,
                16L * 1_048_576L, null, true, "reference");
        int exit = FileConversion.run(forced, stream(stdout), stream(stderr));

        assertEquals(1, exit);
        assertArrayEquals(originalImage, Files.readAllBytes(output));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("E_OUTPUT_COLLISION"));
    }

    @Test void forceCannotReplaceAnImageThroughAReportHardLink() throws Exception {
        Path input = temp.resolve("article.md");
        Path output = temp.resolve("article.html");
        Path image = temp.resolve("asset.png");
        Path report = temp.resolve("report.json");
        byte[] originalImage = new byte[] { 31, 32, 33, 34 };
        Files.write(image, originalImage);
        Files.createLink(report, image);
        Files.write(input, "![image](asset.png)\n".getBytes(StandardCharsets.UTF_8));

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        CliOptions forced = new CliOptions(input, output, null, null, null, false,
                16L * 1_048_576L, report, true, "reference");
        int exit = FileConversion.run(forced, stream(stdout), stream(stderr));

        assertEquals(1, exit);
        assertArrayEquals(originalImage, Files.readAllBytes(image));
        assertArrayEquals(originalImage, Files.readAllBytes(report));
        assertFalse(Files.exists(output));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("E_OUTPUT_COLLISION"));
    }

    @Test void failedEmbedEstimateCannotOverwriteReferencedImageWithReport() throws Exception {
        Path input = temp.resolve("budget.md");
        Path output = temp.resolve("budget.html");
        Path image = temp.resolve("asset.png");
        byte[] original = new byte[800000];
        original[0] = (byte) 0x89;
        original[1] = 0x50;
        original[2] = 0x4e;
        original[3] = 0x47;
        Files.write(image, original);
        Files.write(input, "![image](asset.png)\n".getBytes(StandardCharsets.UTF_8));
        CliOptions forced = new CliOptions(input, output, null, null, null, false,
                1L * 1_048_576L, image, true, "embed");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = FileConversion.run(forced, stream(new ByteArrayOutputStream()), stream(stderr));

        assertEquals(1, exit);
        assertArrayEquals(original, Files.readAllBytes(image));
        assertFalse(Files.exists(output));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("E_OUTPUT_COLLISION"));
    }

    @Test void rejectsImageCollisionIntroducedWhileOutputIsStaged() throws Exception {
        Path input = Files.write(temp.resolve("race.md"), "![image](asset.png)\n".getBytes(StandardCharsets.UTF_8));
        Path image = temp.resolve("asset.png");
        Path output = temp.resolve("race.html");
        byte[] original = new byte[] {1, 2, 3, 4};
        Files.write(image, original);
        FileConversion.OutputFileOperations operations = new FileConversion.OutputFileOperations() {
            @Override public Path stage(Path target, byte[] bytes, String code) {
                Path staged = FileConversion.FILE_OPERATIONS.stage(target, bytes, code);
                try { Files.createLink(target, image); }
                catch (java.io.IOException ex) { throw new AssertionError(ex); }
                return staged;
            }
            @Override public void commit(Path staged, Path target, boolean force, String code) {
                FileConversion.FILE_OPERATIONS.commit(staged, target, force, code);
            }
            @Override public void cleanup(Path staged) { FileConversion.FILE_OPERATIONS.cleanup(staged); }
        };
        CliOptions forced = new CliOptions(input, output, null, null, null, false,
                16L * 1_048_576L, null, true, "reference");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exit = FileConversion.run(forced, stream(new ByteArrayOutputStream()), stream(stderr), operations);
        assertEquals(1, exit);
        assertArrayEquals(original, Files.readAllBytes(image));
        assertTrue(new String(stderr.toByteArray(), StandardCharsets.UTF_8).contains("E_OUTPUT_COLLISION"));
    }

    private CliOptions options(Path input, Path output, Path report) {
        return new CliOptions(input, output, null, null, null, false, 16L * 1_048_576L, report, false);
    }

    private static String jsonPath(Path path) { return path.toString().replace("\\", "\\\\").replace("\"", "\\\""); }

    private Path stageBytes(Path target, byte[] bytes) {
        try {
            Path stage = Files.createTempFile(target.getParent(), ".test-stage-", ".tmp");
            Files.write(stage, bytes);
            return stage;
        } catch (Exception ex) { throw new AssertionError(ex); }
    }

    private static void delete(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); } catch (Exception ex) { throw new AssertionError(ex); }
    }

    private static byte[] reportBytes(Path report) {
        try { return Files.readAllBytes(report); } catch (Exception ex) { throw new AssertionError(ex); }
    }

    private static PrintStream stream(ByteArrayOutputStream bytes) {
        try { return new PrintStream(bytes, true, "UTF-8"); } catch (Exception ex) { throw new AssertionError(ex); }
    }
}
