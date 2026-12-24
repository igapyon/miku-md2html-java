package jp.igapyon.mikumd2html.core;

import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ImageModeTest {
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/odcAAAAASUVORK5CYII=");

    @Test void defaultsToReferenceAndKeepsDataUrlsEmbedded() {
        Resolver resolver = new Resolver();
        ConvertOptions options = new ConvertOptions();
        options.setAssets(resolver);
        ConvertResult result = MikuMd2htmlCore.convertMarkdown("![pixel](pixel.png)", "image.md", options);
        assertTrue(result.isSuccess(), () -> result.getDiagnostics().toString());
        assertTrue(result.getHtml().contains("src=\"./pixel.png\""));
        assertTrue(result.getHtml().contains("img-src data: file: &#39;self&#39;"));
        assertEquals(1, result.getStats().getReferencedImageOccurrences());
        assertEquals(0, result.getStats().getEmbeddedImageOccurrences());
        assertEquals(0, result.getStats().getEmbeddedPayloadBytes());

        String data = "![pixel](data:image/png;base64," + Base64.getEncoder().encodeToString(PNG) + ")";
        ConvertResult dataResult = MikuMd2htmlCore.convertMarkdown(data, "image.md", null);
        assertTrue(dataResult.isSuccess(), () -> dataResult.getDiagnostics().toString());
        assertTrue(dataResult.getHtml().contains("src=\"data:image/png;base64,"));
        assertEquals(1, dataResult.getStats().getEmbeddedImageOccurrences());
    }

    @Test void explicitEmbedWorksAndOldResolverReferenceFailsWithRequiredCode() {
        Resolver resolver = new Resolver();
        ConvertOptions options = new ConvertOptions();
        options.setAssets(resolver);
        options.setImageMode("embed");
        ConvertResult embedded = MikuMd2htmlCore.convertMarkdown("![pixel](pixel.png)", "image.md", options);
        assertTrue(embedded.isSuccess(), () -> embedded.getDiagnostics().toString());
        assertTrue(embedded.getHtml().contains("src=\"data:image/png;base64,"));
        assertTrue(embedded.getHtml().contains("img-src data:;"));
        assertEquals(1, embedded.getStats().getEmbeddedImageOccurrences());

        AssetResolver oldResolver = new AssetResolver() {
            @Override public AssetInfo describe(String path) { return new AssetInfo("pixel-id", "pixel.png", PNG.length); }
            @Override public byte[] read(String id, long maxBytes) { return PNG.clone(); }
        };
        ConvertResult reference = MikuMd2htmlCore.convertMarkdown("![pixel](pixel.png)", "image.md", newOptions(oldResolver, "reference"));
        assertFalse(reference.isSuccess());
        assertTrue(reference.getDiagnostics().stream().anyMatch(d -> "E_ASSET_REFERENCE_REQUIRED".equals(d.getCode())));
    }

    @Test void oversizedSvgHintWithoutPrefixUsesOutputCapEvenWhenContentsChange() {
        long declaredLength = 100L * 1_048_576L + 1;
        AssetResolver resolver = new AssetResolver() {
            @Override public AssetInfo describe(String path) {
                return new AssetInfo("changed-svg", "image.svg", declaredLength);
            }
            @Override public byte[] read(String id, long maxBytes) {
                assertEquals(120L * 1_048_576L, maxBytes);
                return PNG.clone();
            }
        };
        ConvertOptions options = newOptions(resolver, "reference");
        options.setMaxOutputBytes(120L * 1_048_576L);
        ConvertResult result = MikuMd2htmlCore.convertMarkdown("![changed](image.svg)", "image.md", options);
        assertTrue(result.isSuccess());
        assertEquals(1, result.getStats().getOmittedImageOccurrences());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> "W_ASSET_CHANGED".equals(d.getCode())));
    }

    @Test void oversizedEmbeddedPayloadIsRejectedBeforeReading() {
        AssetResolver resolver = new AssetResolver() {
            @Override public AssetInfo describe(String path) {
                return new AssetInfo("large", "large.png", 800000);
            }
            @Override public byte[] read(String id, long maxBytes) {
                fail("Oversized Base64 payload must be rejected before reading");
                return null;
            }
        };
        ConvertOptions options = newOptions(resolver, "embed");
        options.setMaxOutputBytes(1048576);
        ConvertResult result = MikuMd2htmlCore.convertMarkdown("![large](large.png)", "image.md", options);
        assertFalse(result.isSuccess());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> "E_OUTPUT_TOO_LARGE".equals(d.getCode())));
    }

    @Test void documentBudgetRejectsMultipleImagesBeforeAnyRead() {
        AssetResolver resolver = new AssetResolver() {
            @Override public AssetInfo describe(String path) {
                return new AssetInfo(path, path, 390000);
            }
            @Override public byte[] read(String id, long maxBytes) {
                fail("Document budget must be checked before any local embed read");
                return null;
            }
        };
        ConvertOptions options = newOptions(resolver, "embed");
        options.setMaxOutputBytes(1048576);
        ConvertResult result = MikuMd2htmlCore.convertMarkdown(
                "![one](one.png)\n\n![two](two.png)", "image.md", options);
        assertFalse(result.isSuccess());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> "E_OUTPUT_TOO_LARGE".equals(d.getCode())
                && d.getDetails().containsKey("estimatedBytes")));
        assertEquals(0, result.getStats().getOmittedImageOccurrences());
    }

    @Test void repeatedMissingEmbedIsReadOnceAndLeavesNoPlaceholder() {
        final int[] reads = {0};
        AssetResolver resolver = new AssetResolver() {
            @Override public AssetInfo describe(String path) { return new AssetInfo(path, path, PNG.length); }
            @Override public byte[] read(String id, long maxBytes) {
                reads[0]++;
                throw new AssetAccessException("E_IMAGE_NOT_FOUND", "missing");
            }
        };
        ConvertResult result = MikuMd2htmlCore.convertMarkdown("![a](a.png) ![b](a.png)", "image.md", newOptions(resolver, "embed"));
        assertTrue(result.isSuccess());
        assertEquals(1, reads[0]);
        assertEquals(2, result.getStats().getOmittedImageOccurrences());
        assertFalse(result.getHtml().contains("src=\"data:image/svg+xml;base64,"));
        assertTrue(result.getHtml().contains("<img alt=\"a\">"));
    }

    @Test void changedAssetAfterDescriptionIsOmittedWithWarning() {
        final int[] reads = {0};
        AssetResolver resolver = new AssetResolver() {
            @Override public AssetInfo describe(String path) { return new AssetInfo(path, path, PNG.length); }
            @Override public byte[] read(String id, long maxBytes) {
                reads[0]++;
                return java.util.Arrays.copyOf(PNG, PNG.length - 1);
            }
        };
        ConvertResult result = MikuMd2htmlCore.convertMarkdown("![a](a.png) ![b](a.png)", "image.md", newOptions(resolver, "embed"));
        assertTrue(result.isSuccess());
        assertEquals(1, reads[0]);
        assertEquals(2, result.getStats().getOmittedImageOccurrences());
        assertEquals(1, result.getDiagnostics().stream().filter(d -> "W_ASSET_CHANGED".equals(d.getCode())).count());
        assertFalse(result.getHtml().contains("src=\"data:image/svg+xml;base64,"));
    }

    @Test void invalidImageModesAreOptionsErrors() {
        for (String mode : new String[] { null, "", "Reference", " embed ", "copy" }) {
            ConvertOptions options = new ConvertOptions();
            options.setImageMode(mode);
            ConvertResult result = MikuMd2htmlCore.convertMarkdown("", "empty.md", options);
            assertFalse(result.isSuccess(), String.valueOf(mode));
            assertEquals("E_OPTIONS", result.getDiagnostics().get(0).getCode(), String.valueOf(mode));
        }
    }

    private static ConvertOptions newOptions(AssetResolver resolver, String mode) {
        ConvertOptions options = new ConvertOptions(); options.setAssets(resolver); options.setImageMode(mode); return options;
    }

    private static final class Resolver implements AssetResolver {
        final List<String> described = new ArrayList<String>();
        @Override public AssetInfo describe(String path) { described.add(path); return new AssetInfo("pixel-id", "pixel.png", PNG.length); }
        @Override public byte[] read(String id, long maxBytes) { return PNG.clone(); }
        @Override public String reference(String path) { return "./" + path; }
    }
}
