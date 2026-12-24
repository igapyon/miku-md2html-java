package jp.igapyon.mikumd2html.adapters;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Base64;
import jp.igapyon.mikumd2html.core.AssetAccessException;
import jp.igapyon.mikumd2html.core.AssetInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Assumptions;
import static org.junit.jupiter.api.Assertions.*;

class LocalAssetResolverTest {
    @TempDir Path directory;

    @Test void describesAndReadsAnImageInsideTheMarkdownDirectory() throws Exception {
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/odcAAAAASUVORK5CYII=");
        Files.write(directory.resolve("pixel.png"), png);
        LocalAssetResolver resolver = LocalAssetResolver.create(directory.resolve("guide.md"), null);
        AssetInfo info = resolver.describe("pixel.png");
        assertEquals(png.length, info.getByteLength());
        assertArrayEquals(png, resolver.read(info.getId(), png.length));
    }

    @Test void conversionDetectsActualReplacementAfterDescription() throws Exception {
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/odcAAAAASUVORK5CYII=");
        Path image = Files.write(directory.resolve("pixel.png"), png);
        Path replacement = Files.write(directory.resolve("replacement.png"), png);
        LocalAssetResolver delegate = LocalAssetResolver.create(directory.resolve("input.md"), null);
        jp.igapyon.mikumd2html.core.AssetResolver resolver = new jp.igapyon.mikumd2html.core.AssetResolver() {
            @Override public AssetInfo describe(String path) { return delegate.describe(path); }
            @Override public byte[] read(String id, long limit) {
                try {
                    Files.move(replacement, image, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (java.io.IOException ex) {
                    throw new RuntimeException(ex);
                }
                return delegate.read(id, limit);
            }
        };
        jp.igapyon.mikumd2html.core.ConvertOptions options = new jp.igapyon.mikumd2html.core.ConvertOptions();
        options.setImageMode("embed");
        options.setAssets(resolver);
        jp.igapyon.mikumd2html.core.ConvertResult result = jp.igapyon.mikumd2html.core.MikuMd2htmlCore.convertMarkdown(
                "![pixel](pixel.png)", "input.md", options);
        assertTrue(result.isSuccess());
        assertEquals(1, result.getStats().getOmittedImageOccurrences());
        assertTrue(result.getDiagnostics().stream().anyMatch(d -> "W_ASSET_CHANGED".equals(d.getCode())));
        assertFalse(result.getHtml().contains("src=\"data:image/svg+xml;base64,"));
    }

    @Test void rejectsTraversalOutsideTheAssetRoot() throws Exception {
        LocalAssetResolver resolver = LocalAssetResolver.create(directory.resolve("guide.md"), null);
        AssetAccessException error = assertThrows(AssetAccessException.class, () -> resolver.describe("../outside.png"));
        assertEquals("E_ASSET_OUTSIDE_ROOT", error.getCode());
        assertEquals(directory.toRealPath().getParent().resolve("outside.png").normalize(), resolver.getReferencedPaths().get(0));
    }

    @Test void retainsMissingCandidatePathsForOutputCollisionChecks() throws Exception {
        LocalAssetResolver resolver = LocalAssetResolver.create(directory.resolve("guide.md"), null);
        AssetAccessException error = assertThrows(AssetAccessException.class, () -> resolver.describe("missing.png"));
        assertEquals("E_IMAGE_NOT_FOUND", error.getCode());
        assertEquals(directory.toRealPath().resolve("missing.png").normalize(), resolver.getReferencedPaths().get(0));
    }

    @Test void reportsDisappearanceAfterDescribeForBothReadModes() throws Exception {
        Path image = Files.write(directory.resolve("pixel.png"), new byte[] {1, 2, 3});
        LocalAssetResolver resolver = LocalAssetResolver.create(directory.resolve("guide.md"), null);
        AssetInfo info = resolver.describe("pixel.png");
        Files.delete(image);
        assertEquals("E_ASSET_CHANGED",
                assertThrows(AssetAccessException.class, () -> resolver.read(info.getId(), 100)).getCode());
        assertEquals("E_ASSET_CHANGED",
                assertThrows(AssetAccessException.class, () -> resolver.readPrefix(info.getId(), 2)).getCode());
    }

    @Test void rejectsSameSizeRewriteWithRestoredModificationTimeOnUnix() throws Exception {
        Path image = Files.write(directory.resolve("pixel.png"), new byte[] {1, 2, 3});
        Assumptions.assumeTrue(image.getFileSystem().supportedFileAttributeViews().contains("unix"));
        FileTime original = Files.getLastModifiedTime(image);
        FileTime originalChange = (FileTime) Files.getAttribute(image, "unix:ctime");
        LocalAssetResolver resolver = LocalAssetResolver.create(directory.resolve("guide.md"), null);
        AssetInfo info = resolver.describe("pixel.png");

        Files.write(image, new byte[] {4, 5, 6});
        Files.setLastModifiedTime(image, original);
        Assumptions.assumeTrue(original.equals(Files.getLastModifiedTime(image))
                && !originalChange.equals(Files.getAttribute(image, "unix:ctime")),
                "filesystem must preserve the restored mtime and expose a changed ctime");

        assertEquals("E_ASSET_CHANGED",
                assertThrows(AssetAccessException.class, () -> resolver.read(info.getId(), 100)).getCode());
        assertEquals("E_ASSET_CHANGED",
                assertThrows(AssetAccessException.class, () -> resolver.readPrefix(info.getId(), 2)).getCode());
    }

    @Test void detectsSubMillisecondModificationWhenTheFilesystemPreservesIt() throws Exception {
        Path image = directory.resolve("pixel.png");
        Files.write(image, new byte[] {1, 2, 3});
        LocalAssetResolver resolver = LocalAssetResolver.create(directory.resolve("guide.md"), null);
        AssetInfo info = resolver.describe("pixel.png");

        FileTime original = Files.getLastModifiedTime(image);
        Instant changedInstant = Instant.ofEpochMilli(original.toMillis()).plusNanos(1L);
        FileTime changed = FileTime.from(changedInstant);
        Files.setLastModifiedTime(image, changed);
        FileTime observed = Files.getLastModifiedTime(image);
        Assumptions.assumeTrue(changed.equals(observed) && original.toMillis() == observed.toMillis(),
                "filesystem does not preserve a sub-millisecond mtime change");

        AssetAccessException error = assertThrows(AssetAccessException.class, () -> resolver.read(info.getId(), 100L));
        assertEquals("E_ASSET_CHANGED", error.getCode());
    }
}
