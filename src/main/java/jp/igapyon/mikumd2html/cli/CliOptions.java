package jp.igapyon.mikumd2html.cli;

import java.nio.file.Path;

public final class CliOptions {
    public final Path input;
    public final Path output;
    public final String title;
    public final String lang;
    public final Path assetRoot;
    public final boolean noToc;
    public final long maxOutputBytes;
    public final Path reportJson;
    public final boolean force;
    public final String imageMode;
    public final String theme;
    public final int tocDepth;
    public final boolean preserveFrontMatter;

    CliOptions(Path input, Path output, String title, String lang, Path assetRoot, boolean noToc,
            long maxOutputBytes, Path reportJson, boolean force) {
        this(input, output, title, lang, assetRoot, noToc, maxOutputBytes, reportJson, force, "reference");
    }

    CliOptions(Path input, Path output, String title, String lang, Path assetRoot, boolean noToc,
            long maxOutputBytes, Path reportJson, boolean force, String imageMode) {
        this(input, output, title, lang, assetRoot, noToc, maxOutputBytes, reportJson, force, imageMode, 6, false);
    }

    CliOptions(Path input, Path output, String title, String lang, Path assetRoot, boolean noToc,
            long maxOutputBytes, Path reportJson, boolean force, String imageMode,
            int tocDepth, boolean preserveFrontMatter) {
        this(input, output, title, lang, assetRoot, noToc, maxOutputBytes, reportJson, force, imageMode, tocDepth, preserveFrontMatter, "default");
    }

    CliOptions(Path input, Path output, String title, String lang, Path assetRoot, boolean noToc,
            long maxOutputBytes, Path reportJson, boolean force, String imageMode,
            int tocDepth, boolean preserveFrontMatter, String theme) {
        this.theme = theme;
        this.tocDepth = tocDepth;
        this.preserveFrontMatter = preserveFrontMatter;
        this.input = input; this.output = output; this.title = title; this.lang = lang; this.assetRoot = assetRoot;
        this.noToc = noToc; this.maxOutputBytes = maxOutputBytes; this.reportJson = reportJson; this.force = force;
        this.imageMode = imageMode;
    }
}
