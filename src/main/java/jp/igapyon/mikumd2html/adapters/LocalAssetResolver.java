package jp.igapyon.mikumd2html.adapters;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jp.igapyon.mikumd2html.core.AssetAccessException;
import jp.igapyon.mikumd2html.core.AssetInfo;
import jp.igapyon.mikumd2html.core.ImageReferenceTracker;
import jp.igapyon.mikumd2html.core.PrefixAssetResolver;

/** Local filesystem adapter with both lexical and canonical root containment checks. */
public final class LocalAssetResolver implements PrefixAssetResolver, ImageReferenceTracker {
    private static final class Record {
        final Path path;
        final long size;
        final boolean regularFile;
        final Object fileKey;
        final FileTime modified;
        final FileTime changed;

        Record(Path path) throws IOException {
            this.path = path;
            if (path.getFileSystem().supportedFileAttributeViews().contains("unix")) {
                Map<String, Object> attributes = Files.readAttributes(path,
                        "unix:size,isRegularFile,fileKey,lastModifiedTime,ctime", LinkOption.NOFOLLOW_LINKS);
                size = (Long) attributes.get("size");
                regularFile = (Boolean) attributes.get("isRegularFile");
                fileKey = attributes.get("fileKey");
                modified = (FileTime) attributes.get("lastModifiedTime");
                changed = (FileTime) attributes.get("ctime");
            } else {
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                size = attributes.size();
                regularFile = attributes.isRegularFile();
                fileKey = attributes.fileKey();
                modified = attributes.lastModifiedTime();
                changed = null;
            }
        }
    }

    private final Path root;
    private final Path base;
    private final Path outputFile;
    private final Map<String, Record> records = new HashMap<String, Record>();
    private final java.util.Set<Path> referencedCandidates = new java.util.LinkedHashSet<Path>();
    private boolean referenceScanComplete;

    private LocalAssetResolver(Path root, Path base, Path outputFile) { this.root = root; this.base = base; this.outputFile = outputFile; }

    public static LocalAssetResolver create(Path markdownFile, Path assetRoot) {
        try {
            Path markdown = markdownFile.toAbsolutePath().normalize();
            Path rootCandidate = assetRoot == null ? markdown.getParent() : assetRoot.toAbsolutePath().normalize();
            if (rootCandidate == null || !Files.isDirectory(rootCandidate)) throw new IOException("asset root is not a directory");
            Path root = rootCandidate.toRealPath();
            Path base = markdown.getParent().toRealPath();
            return new LocalAssetResolver(root, base, null);
        } catch (IOException ex) {
            throw new AssetAccessException("E_IMAGE_READ", "Asset root is not a readable directory.", ex);
        }
    }

    public static LocalAssetResolver create(Path markdownFile, Path assetRoot, Path outputFile) {
        try {
            Path markdown = markdownFile.toAbsolutePath().normalize();
            Path rootCandidate = assetRoot == null ? markdown.getParent() : assetRoot.toAbsolutePath().normalize();
            if (rootCandidate == null || !Files.isDirectory(rootCandidate)) throw new IOException("asset root is not a directory");
            Path root = rootCandidate.toRealPath();
            Path base = markdown.getParent().toRealPath();
            Path output = LocalAssetPaths.canonicalPotentialPath(outputFile);
            return new LocalAssetResolver(root, base, output);
        } catch (IOException ex) {
            throw new AssetAccessException("E_IMAGE_READ", "Asset root or output path could not be resolved.", ex);
        }
    }

    @Override public synchronized String reference(String decodedRelativePath) {
        Path candidate = base.resolve(Paths.get(decodedRelativePath)).normalize();
        recordReference(decodedRelativePath);
        try {
            Path canonical = LocalAssetPaths.canonicalPotentialPath(candidate);
            if (!LocalAssetPaths.isWithin(root, canonical)) {
                throw new AssetAccessException("E_ASSET_OUTSIDE_ROOT", "Image asset resolves outside the configured asset root: " + decodedRelativePath);
            }
            if (outputFile == null) {
                throw new AssetAccessException("E_IMAGE_REFERENCE", "A local image reference requires an HTML output path.");
            }
            return LocalAssetPaths.relativeImageHref(outputFile, candidate);
        } catch (AssetAccessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new AssetAccessException("E_IMAGE_READ", "Image asset path could not be resolved: " + decodedRelativePath, ex);
        }
    }

    @Override public synchronized AssetInfo describe(String decodedRelativePath) {
        try {
            Path relative = Paths.get(decodedRelativePath);
            if (relative.isAbsolute()) throw new AssetAccessException("E_IMAGE_URI", "The image path is not a supported relative URL path.");
            Path candidate = base.resolve(relative).normalize();
            recordReference(decodedRelativePath);
            if (!candidate.startsWith(root)) throw new AssetAccessException("E_ASSET_OUTSIDE_ROOT", "Image asset resolves outside the configured asset root: " + decodedRelativePath);
            Path canonical = candidate.toRealPath();
            if (!canonical.startsWith(root)) throw new AssetAccessException("E_ASSET_OUTSIDE_ROOT", "Image asset resolves outside the configured asset root: " + decodedRelativePath);
            Record record = new Record(canonical);
            if (!record.regularFile || record.size < 0) throw new AssetAccessException("E_IMAGE_READ", "Image asset is not a regular file: " + decodedRelativePath);
            String id = canonical.toString();
            records.put(id, record);
            return new AssetInfo(id, root.relativize(canonical).toString().replace(canonical.getFileSystem().getSeparator(), "/"), record.size);
        } catch (AssetAccessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new AssetAccessException("E_IMAGE_NOT_FOUND", "Image asset could not be inspected: " + decodedRelativePath, ex);
        }
    }

    @Override public synchronized byte[] read(String id, long maxBytes) {
        Record record = records.get(id);
        if (record == null) throw new AssetAccessException("E_ASSET_CHANGED", "Image asset was not described before reading.");
        try {
            Path current = verifyBeforeRead(record);
            if (record.size > maxBytes) throw new AssetAccessException("E_OUTPUT_TOO_LARGE", "Image asset exceeds the configured output limit.");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream((int) Math.min(record.size, 65536L));
            try (InputStream input = Files.newInputStream(current)) {
                byte[] buffer = new byte[32768];
                int count;
                long total = 0;
                while ((count = input.read(buffer)) >= 0) {
                    total += count;
                    if (total > maxBytes || total > record.size) throw new AssetAccessException("E_OUTPUT_TOO_LARGE", "Image asset exceeded the bounded read limit.");
                    bytes.write(buffer, 0, count);
                }
            }
            try {
                Record after = new Record(current);
                if (bytes.size() != record.size || !same(record, after)) {
                    throw new AssetAccessException("E_ASSET_CHANGED", "Image asset changed while it was being read.");
                }
            } catch (IOException ex) {
                throw new AssetAccessException("E_ASSET_CHANGED", "Image asset changed while it was being read.", ex);
            }
            return bytes.toByteArray();
        } catch (AssetAccessException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new AssetAccessException("E_IMAGE_READ", "Image asset could not be read.", ex);
        }
    }

    @Override public synchronized byte[] readPrefix(String id, long maxBytes) {
        if (maxBytes < 1) throw new IllegalArgumentException("readPrefix maxBytes must be positive.");
        Record record = records.get(id);
        if (record == null) throw new AssetAccessException("E_ASSET_CHANGED", "Image asset was not described before reading.");
        try {
            Path current = verifyBeforeRead(record);
            int length = (int) Math.min(maxBytes, record.size);
            byte[] bytes = new byte[length];
            try (java.nio.channels.SeekableByteChannel channel = Files.newByteChannel(current)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    int read = channel.read(buffer);
                    if (read < 0) throw new AssetAccessException("E_ASSET_CHANGED", "Image asset changed while its header was being read.");
                }
            }
            Record after = new Record(current);
            if (!same(record, after)) throw new AssetAccessException("E_ASSET_CHANGED", "Image asset changed while its header was being read.");
            return bytes;
        } catch (AssetAccessException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new AssetAccessException("E_IMAGE_READ", "Image asset prefix could not be read.", ex);
        }
    }

    private Path verifyBeforeRead(Record record) {
        try {
            Path current = record.path.toRealPath();
            Record attributes = new Record(current);
            if (!current.equals(record.path) || !current.startsWith(root) || !same(record, attributes)) {
                throw new AssetAccessException("E_ASSET_CHANGED", "Image asset changed after inspection.");
            }
            return current;
        } catch (IOException ex) {
            throw new AssetAccessException("E_ASSET_CHANGED", "Image asset changed or disappeared after inspection.", ex);
        }
    }

    private static boolean same(Record record, Record observed) {
        return observed.regularFile && observed.size == record.size && record.modified.equals(observed.modified)
                && java.util.Objects.equals(record.fileKey, observed.fileKey)
                && java.util.Objects.equals(record.changed, observed.changed);
    }

    public synchronized List<Path> getAssetPaths() {
        List<Path> paths = new ArrayList<Path>();
        for (Record record : records.values()) paths.add(record.path);
        return paths;
    }

    public synchronized List<Path> getReferencedPaths() {
        return new ArrayList<Path>(referencedCandidates);
    }

    @Override public synchronized void recordReference(String decodedRelativePath) {
        referencedCandidates.add(base.resolve(Paths.get(decodedRelativePath)).normalize());
    }

    @Override public synchronized void completeReferenceScan() {
        referenceScanComplete = true;
    }

    @Override public synchronized boolean isReferenceScanComplete() {
        return referenceScanComplete;
    }
}
