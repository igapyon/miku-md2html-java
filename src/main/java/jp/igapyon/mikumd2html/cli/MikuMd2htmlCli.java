package jp.igapyon.mikumd2html.cli;

import java.io.PrintStream;
import jp.igapyon.mikumd2html.core.MikuMd2htmlMetadata;

/** Thin executable boundary; argument parsing and conversion remain independently testable. */
public final class MikuMd2htmlCli {
    private static final String CLI_COMMAND = "java -jar miku-md2html-java-" + MikuMd2htmlMetadata.VERSION + ".jar";
    private static final String HELP = MikuMd2htmlMetadata.PRODUCT_NAME + " " + MikuMd2htmlMetadata.VERSION + "\n"
            + "\n"
            + "Convert one local Markdown file into an HTML file. Local raster images are referenced by default.\n"
            + "\n"
            + "Usage:\n"
            + "  " + CLI_COMMAND + " <input.md> --out <output.html> [options]\n"
            + "  " + CLI_COMMAND + " --help\n"
            + "  " + CLI_COMMAND + " --version\n"
            + "\n"
            + "Inputs and images:\n"
            + "  Provide one regular UTF-8 .md or .markdown file. The HTML size cap also\n"
            + "  limits the size of the Markdown input.\n"
            + "  Image paths resolve from the Markdown file's directory. --asset-root changes\n"
            + "  the directory under which local image files are allowed. Remote images are rejected.\n"
            + "  By default, raster image URLs are relative to the generated HTML and point\n"
            + "  to the original files. Use --image-mode embed to include supported local\n"
            + "  raster images. Supported SVG and data URL images are embedded in either mode.\n"
            + "\n"
            + "Files written:\n"
            + "  --out is required. --report-json writes an optional report. Missing output\n"
            + "  directories are created. Existing destinations are protected unless --force\n"
            + "  is given. Symlinks, directories, special files, and collisions with inputs,\n"
            + "  referenced images, or the other destination are refused even with --force.\n"
            + "\n"
            + "Automation:\n"
            + "  Successful conversion prints one summary line to stdout. Diagnostics go to\n"
            + "  stderr. HTML and JSON are written to their specified files.\n"
            + "  Read schemaVersion (\"2\"), success, exitCode, and diagnostics from the JSON\n"
            + "  report when available. Warnings alone allow exit 0, and some images may be\n"
            + "  omitted. If saving the report fails after HTML is saved, exit 1 is returned\n"
            + "  and the HTML remains. Usage errors may occur before a report is written.\n"
            + "\n"
            + "Exit codes:\n"
            + "  0  Success, possibly with warnings.\n"
            + "  1  Input, conversion, or file I/O failure.\n"
            + "  2  Invalid command-line usage.\n"
            + "  3  Unexpected internal error.\n"
            + "\n"
            + "Options:\n"
            + "  --out <file>             Required .html destination.\n"
            + "  --title <text>           Override the document title.\n"
            + "  --lang <tag>             Set the document language (default: ja).\n"
            + "  --asset-root <directory> Allow local image files under this directory.\n"
            + "  --image-mode <mode>      reference (default) or embed local raster images.\n"
            + "  --no-toc                 Omit the generated table of contents.\n"
            + "  --preserve-front-matter  Include source YAML in an HTML head comment.\n"
            + "  --toc-depth <n>           Include headings through level n (1–6, default: 6).\n"
            + "  --max-output-mib <n>     HTML size limit from 1 through 1024 MiB (default: 100).\n"
            + "  --report-json <file>     Write a JSON result report to this path.\n"
            + "  --force                  Allow replacement of existing regular output/report files.\n"
            + "  --help                   Show this help.\n"
            + "  --version                Show the full package version.\n"
            + "\n"
            + "Viewing:\n"
            + "  Open the generated HTML in a browser with JavaScript enabled. Use the Theme\n"
            + "  (テーマ) menu at the top to choose Default, Ember, or Harbor.\n"
            + "  The Java viewer highlights recognized Markdown code fences offline when\n"
            + "  JavaScript is enabled. With JavaScript disabled, code remains plain text.\n"
            + "  The Node.js CLI adds highlighting during conversion.\n"
            + "\n"
            + "Examples:\n"
            + "  " + CLI_COMMAND + " ./guide.md --out ./out/guide.html\n"
            + "  " + CLI_COMMAND + " ./guide.md --out ./out/embedded.html --image-mode embed --report-json ./out/result.json\n"
            + "\n"
            + "Reference:\n"
            + "  See docs/cli.md in the project source for the full CLI and report contract.\n";

    private MikuMd2htmlCli() { }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 1 && "--help".equals(args[0])) { out.print(HELP); return 0; }
        if (args.length == 1 && "--version".equals(args[0])) { out.println(MikuMd2htmlMetadata.PRODUCT_NAME + " " + MikuMd2htmlMetadata.VERSION); return 0; }
        final CliOptions options;
        try { options = CliArguments.parse(args); }
        catch (CliUsageException ex) {
            err.println("error E_USAGE " + ex.getMessage());
            err.println(MikuMd2htmlMetadata.PRODUCT_NAME + " " + MikuMd2htmlMetadata.VERSION);
            err.println("Usage: " + CLI_COMMAND + " <input.md> --out <output.html> [options]");
            return 2;
        } catch (RuntimeException ex) {
            err.println("error E_USAGE Invalid argument path or value.");
            return 2;
        }
        try { return FileConversion.run(options, out, err); }
        catch (Throwable ex) { err.println("error E_INTERNAL Unexpected internal error."); return 3; }
    }

    public static void main(String[] args) {
        int exit = run(args, System.out, System.err);
        if (exit != 0) System.exit(exit);
    }
}
