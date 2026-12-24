package jp.igapyon.mikumd2html.core.markdown;

import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.footnotes.FootnoteExtension;
import com.vladsch.flexmark.ext.footnotes.FootnoteBlock;
import com.vladsch.flexmark.ast.FencedCodeBlock;
import com.vladsch.flexmark.ast.Code;
import com.vladsch.flexmark.ast.Image;
import com.vladsch.flexmark.ast.ImageRef;
import com.vladsch.flexmark.ast.Link;
import com.vladsch.flexmark.ast.ListItem;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ext.tables.TableBlock;
import com.vladsch.flexmark.ext.tables.TableCell;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.ast.HtmlBlock;
import com.vladsch.flexmark.ast.HtmlInline;
import com.vladsch.flexmark.html.AttributeProvider;
import com.vladsch.flexmark.html.IndependentAttributeProviderFactory;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.html.renderer.AttributablePart;
import com.vladsch.flexmark.html.renderer.CoreNodeRenderer;
import com.vladsch.flexmark.html.renderer.LinkResolverContext;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.data.MutableDataSet;
import com.vladsch.flexmark.util.html.MutableAttributes;
import com.vladsch.flexmark.util.misc.Extension;
import com.vladsch.flexmark.util.sequence.BasedSequence;
import com.vladsch.flexmark.util.sequence.builder.SequenceBuilder;
import jp.igapyon.mikumd2html.core.ArticleSanitizer;
import jp.igapyon.mikumd2html.core.Diagnostic;
import jp.igapyon.mikumd2html.core.Diagnostics;
import jp.igapyon.mikumd2html.core.DocumentStructure;
import jp.igapyon.mikumd2html.core.HtmlEscape;
import jp.igapyon.mikumd2html.core.ImageEmbeddingSession;
import jp.igapyon.mikumd2html.core.MarkdownDocument;
import jp.igapyon.mikumd2html.core.Slug;
import jp.igapyon.mikumd2html.core.SourcePosition;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Internal adapter: only the CommonMark/GFM parser profile is exposed to the product core. */
public final class FlexmarkAdapter {
    private static final Pattern HEADING = Pattern.compile("(?s)<h([1-6])>(.*?)</h\\1>");
    private static final Pattern ACTIVE_HTML = Pattern.compile("(?is)<\\s*(script|style|iframe|object|embed|form|button|audio|video|source|select|textarea|option|template|base|meta|link)\\b");
    private static final Set<String> ALLOWED_TAGS = new HashSet<String>(Arrays.asList(
            "p div span h1 h2 h3 h4 h5 h6 br hr em strong del s ins u sub sup code pre kbd samp blockquote ul ol li a img table thead tbody tfoot tr th td caption details summary dl dt dd input".split(" ")));
    private static final Set<String> DROPPED_TAGS = new HashSet<String>(Arrays.asList(
            "script style link base meta iframe object embed form button audio video source select textarea option template".split(" ")));

    private final List<Diagnostic> diagnostics;
    private final int lineOffset;
    private final ImageEmbeddingSession images;
    private ImageSourceIndex imageSourceIndex;
    private final String codeLanguageMarker = "data-miku-fence-" + java.util.UUID.randomUUID().toString().replace("-", "");
    private final Map<String, Integer> diagnosedUnsafeLinks = new LinkedHashMap<String, Integer>();

    public FlexmarkAdapter(List<Diagnostic> diagnostics, int lineOffset, ImageEmbeddingSession images) {
        this.diagnostics = diagnostics;
        this.lineOffset = lineOffset;
        this.images = images;
    }

    public MarkdownDocument parse(String markdown) {
        imageSourceIndex = new ImageSourceIndex(markdown, lineOffset);
        final GeneratedTableWhitespace generatedTableWhitespace = new GeneratedTableWhitespace();
        MutableDataSet options = new MutableDataSet();
        options.set(Parser.EXTENSIONS, Arrays.<Extension>asList(
                TablesExtension.create(),
                AutolinkExtension.create(),
                StrikethroughExtension.create(),
                TaskListExtension.create(),
                FootnoteExtension.create()));
        options.set(TablesExtension.APPEND_MISSING_COLUMNS, true);
        options.set(TablesExtension.DISCARD_EXTRA_COLUMNS, true);
        options.set(TablesExtension.COLUMN_SPANS, false);
        options.set(TablesExtension.HEADER_SEPARATOR_COLUMN_MATCH, true);
        options.set(HtmlRenderer.SOFT_BREAK, " ");
        options.set(HtmlRenderer.HARD_BREAK, "<br>\n");
        options.set(HtmlRenderer.RENDER_HEADER_ID, false);
        options.set(HtmlRenderer.GENERATE_HEADER_ID, false);

        Parser parser = Parser.builder(options).build();
        Node tree = parser.parse(markdown);
        splitListTables(tree, parser);
        unescapeTableCodePipes(tree);
        collectUnsafeLinks(tree);
        HtmlRenderer renderer = HtmlRenderer.builder(options).attributeProviderFactory(new IndependentAttributeProviderFactory() {
            @Override public AttributeProvider apply(LinkResolverContext context) {
                return new AttributeProvider() {
                    @Override public void setAttributes(Node node, AttributablePart part, MutableAttributes attributes) {
                        if (node instanceof FencedCodeBlock && CoreNodeRenderer.CODE_CONTENT.equals(part)) {
                            // The renderer supplies this class; it is not an author HTML attribute.
                            attributes.remove("class");
                            String language = codeLanguage(((FencedCodeBlock) node).getInfo().toString());
                            if (language != null) attributes.replaceValue(codeLanguageMarker, language);
                            return;
                        }
                        if (!AttributablePart.NODE.equals(part) && !AttributablePart.LINK.equals(part)) return;
                        if (node instanceof TableBlock && AttributablePart.NODE.equals(part)) {
                            attributes.addValue(generatedTableWhitespace.getAttributeName(), generatedTableWhitespace.register(node));
                            return;
                        }
                        if (!(node instanceof Image) && !(node instanceof ImageRef)) return;
                        String id = imageSourceIndex.register(node);
                        if (id != null) attributes.addValue(imageSourceIndex.getAttributeName(), id);
                    }
                };
            }
        }).build();
        String html = renderer.render(tree);
        collectSuppressedActiveHtml(tree, html);
        html = adaptFootnotes(html, collectFootnoteLabels(tree));
        html = normalizeGeneratedHtml(html);
        html = sanitizeHtmlFragment(generatedTableWhitespace.prepare(html));
        List<DocumentStructure.Heading> headings = new ArrayList<DocumentStructure.Heading>();
        String article = assignHeadingIds(html, headings);
        return new MarkdownDocument(article, headings);
    }

    private static void unescapeTableCodePipes(Node root) {
        for (Node node : root.getDescendants()) {
            if (!(node instanceof Code) || node.getAncestorOfType(TableCell.class) == null) continue;
            Code code = (Code) node;
            BasedSequence text = code.getText();
            SequenceBuilder updated = SequenceBuilder.emptyBuilder(text);
            int start = 0;
            int backslashes = 0;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (ch == '\\') {
                    backslashes++;
                    continue;
                }
                if (ch == '|' && backslashes % 2 == 1) {
                    updated.append(text.subSequence(start, i - 1));
                    start = i;
                }
                backslashes = 0;
            }
            if (start > 0) {
                updated.append(text.subSequence(start, text.length()));
                code.setText(updated.toSequence());
            }
        }
    }

    private static void splitListTables(Node root, Parser parser) {
        List<Paragraph> paragraphs = new ArrayList<>();
        for (Node node : root.getDescendants()) {
            if (node instanceof Paragraph && node.getParent() instanceof ListItem) paragraphs.add((Paragraph) node);
        }
        for (Paragraph paragraph : paragraphs) {
            List<BasedSequence> lines = paragraph.getContentLines();
            for (int header = 1; header + 1 < lines.size(); header++) {
                String divider = lines.get(header + 1).toString().trim();
                if (!lines.get(header).toString().contains("|") || !divider.matches("[ |:\\t-]+")
                        || !divider.contains("-")) continue;
                Node suffix = parser.parse(lines.get(header).baseSubSequence(
                        lines.get(header).getStartOffset(), lines.get(lines.size() - 1).getEndOffset()));
                if (!(suffix.getFirstChild() instanceof TableBlock) || suffix.getFirstChild().getNext() != null) continue;
                Node prefix = parser.parse(lines.get(0).baseSubSequence(
                        lines.get(0).getStartOffset(), lines.get(header - 1).getEndOffset()));
                if (!(prefix.getFirstChild() instanceof Paragraph) || prefix.getFirstChild().getNext() != null) continue;
                // Keep the original list item and source-backed slices for both blocks.
                paragraph.insertBefore(prefix.getFirstChild());
                paragraph.insertBefore(suffix.getFirstChild());
                paragraph.unlink();
                break;
            }
        }
    }

    /** Flexmark omits some raw active HTML before the rendered HTML reaches jsoup. */
    private void collectSuppressedActiveHtml(Node root, String renderedHtml) {
        Map<String, Integer> renderedCounts = new LinkedHashMap<String, Integer>();
        Map<String, Integer> sourceCounts = new LinkedHashMap<String, Integer>();
        Matcher rendered = ACTIVE_HTML.matcher(renderedHtml);
        while (rendered.find()) {
            String tag = rendered.group(1).toLowerCase(java.util.Locale.ROOT);
            renderedCounts.put(tag, count(renderedCounts, tag) + 1);
        }
        for (Node node : root.getDescendants()) {
            if (!(node instanceof HtmlBlock) && !(node instanceof HtmlInline)) continue;
            Matcher matcher = ACTIVE_HTML.matcher(node.getChars().toString());
            while (matcher.find()) {
                String tag = matcher.group(1).toLowerCase(java.util.Locale.ROOT);
                int seen = count(sourceCounts, tag) + 1;
                sourceCounts.put(tag, seen);
                if (seen <= count(renderedCounts, tag)) continue;
                // The HTML sanitizer reports elements that survive rendering. Report only
                // source elements Flexmark already suppressed, to avoid duplicate warnings.
                // A raw user tag cannot be supplied by the generated document shell here.
                com.vladsch.flexmark.util.misc.Pair<Integer, Integer> location = node.lineColumnAtStart();
                Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED",
                        "An active HTML element and its contents were removed: " + tag + ".", "markdown",
                        new SourcePosition(Math.max(1, lineOffset + location.getFirst()), Math.max(1, location.getSecond())));
            }
        }
    }

    private static int count(Map<String, Integer> counts, String key) {
        Integer value = counts.get(key);
        return value == null ? 0 : value;
    }

    private String sanitizeHtmlFragment(GeneratedTableWhitespace.PreparedHtml prepared) {
        String html = prepared.getHtml();
        org.jsoup.parser.Parser parser = org.jsoup.parser.Parser.htmlParser().setTrackPosition(true);
        Document document = Document.createShell("");
        List<org.jsoup.nodes.Node> fragment = parser.parseFragmentInput(html, document.body(), "");
        java.util.Map<Element, Integer> generatedTables = prepared.identify(fragment);
        for (org.jsoup.nodes.Node node : fragment) document.body().appendChild(node);
        document.outputSettings().prettyPrint(false).syntax(Document.OutputSettings.Syntax.html)
                .escapeMode(org.jsoup.nodes.Entities.EscapeMode.base);
        sanitizeChildren(document.body());
        // Flexmark can emit an empty body for a header-only Markdown table.
        // Node omits it. Leave author-provided HTML tables as parsed.
        for (Element table : generatedTables.keySet()) {
            for (Element section : table.children()) {
                if ("tbody".equals(section.normalName()) && section.childrenSize() == 0
                        && section.text().isEmpty()) section.remove();
            }
        }
        GeneratedTableWhitespace.addRequiredWhitespace(generatedTables);
        String sanitized = document.body().html();
        sanitized = sanitized.replaceAll("(?i)(<input\\b[^>]*>)&nbsp;", "$1 ");
        return sanitized.replace("&amp;", "&#x26;");
    }

    private void sanitizeChildren(Element parent) {
        for (org.jsoup.nodes.Node node : new ArrayList<org.jsoup.nodes.Node>(parent.childNodes())) {
            if (node instanceof Comment) {
                node.remove();
                Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED", "An HTML comment was removed.",
                        "markdown", sourcePosition(node));
                continue;
            }
            if (!(node instanceof Element)) continue;
            Element element = (Element) node;
            String tag = element.normalName();
            if ("svg".equals(tag)) {
                replaceInlineSvg(element);
                continue;
            }
            if (DROPPED_TAGS.contains(tag)) {
                Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED",
                        "An active HTML element and its contents were removed: " + tag + ".", "markdown", sourcePosition(element));
                element.remove();
                continue;
            }
            if (!ALLOWED_TAGS.contains(tag)) {
                Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED",
                        "An unsupported HTML tag was unwrapped: " + tag + ".", "markdown", sourcePosition(element));
                sanitizeChildren(element);
                element.unwrap();
                continue;
            }
            ImageSourceIndex.Span imageSpan = "img".equals(tag) ? imageSourceIndex.consume(element) : null;
            String codeLanguage = "code".equals(tag) ? element.attr(codeLanguageMarker) : "";
            element.removeAttr(codeLanguageMarker);
            sanitizeAttributes(element);
            if (!codeLanguage.isEmpty()) element.attr("data-miku-code-language", codeLanguage);
            if ("img".equals(tag)) {
                replaceImage(element, imageSpan);
                continue;
            }
            sanitizeChildren(element);
        }
    }

    private static String codeLanguage(String info) {
        switch (info.trim().split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT)) {
            case "md": case "markdown": return "markdown";
            case "java": return "java";
            case "js": case "javascript": case "ecmascript": case "node": case "nodejs": return "javascript";
            case "ts": case "typescript": return "typescript";
            case "py": case "python": case "python3": return "python";
            case "css": return "css";
            case "htm": case "html": return "html";
            case "svg": case "xml": return "xml";
            case "json": return "json";
            case "shell": case "sh": case "bash": return "bash";
            case "yml": case "yaml": return "yaml";
            case "patch": case "diff": return "diff";
            case "ps1": case "pwsh": case "powershell": return "powershell";
            default: return null;
        }
    }

    private void sanitizeAttributes(Element element) {
        String tag = element.normalName();
        String originalClass = element.attr("class");
        boolean generatedTaskInput = "input".equals(tag) && "task-list-item-checkbox".equals(originalClass);
        List<String> removed = new ArrayList<String>();
        for (Attribute attribute : new ArrayList<Attribute>(element.attributes().asList())) {
            String key = attribute.getKey().toLowerCase(java.util.Locale.ROOT);
            String value = attribute.getValue();
            if ("class".equals(key) && ("contains-task-list".equals(value)
                    || "task-list-item".equals(value) || "task-list-item-checkbox".equals(value))) {
                element.removeAttr(key);
                continue;
            }
            if (generatedTaskInput && "readonly".equals(key)) {
                element.removeAttr(key);
                continue;
            }
            boolean keep = "title".equals(key);
            if ("a".equals(tag) && "href".equals(key)) {
                if (ArticleSanitizer.isSafeLink(value)) keep = true;
                else {
                    element.removeAttr(key);
                    if (!consumeDiagnosedUnsafeLink(value)) {
                        Diagnostics.add(diagnostics, "warning", "W_LINK_REMOVED",
                                "A link with an unsafe or unsupported URL was removed.", "markdown", sourcePosition(element));
                    }
                    continue;
                }
            }
            if ("a".equals(tag) && "id".equals(key) && value.matches("miku-fnref-[A-Za-z0-9_.:-]+(?:-[0-9]+)?")) keep = true;
            if ("a".equals(tag) && "aria-describedby".equals(key) && "miku-footnote-label".equals(value)) keep = true;
            if ("a".equals(tag) && "aria-label".equals(key) && value.matches("Back to reference [0-9]+(?:-[0-9]+)?")) keep = true;
            if ("img".equals(tag) && "src".equals(key)) keep = true;
            if ("img".equals(tag) && "alt".equals(key)) keep = true;
            if ("img".equals(tag) && ("width".equals(key) || "height".equals(key)) && positiveInteger(value)) keep = true;
            if (("td".equals(tag) || "th".equals(tag)) && ("colspan".equals(key) || "rowspan".equals(key)) && positiveInteger(value)) keep = true;
            if (("td".equals(tag) || "th".equals(tag)) && "align".equals(key) && isAlignment(value)) {
                element.attr("data-miku-align", value.toLowerCase(java.util.Locale.ROOT));
                element.removeAttr(key);
                continue;
            }
            if (("td".equals(tag) || "th".equals(tag)) && "data-miku-align".equals(key) && isAlignment(value)) keep = true;
            if ("details".equals(tag) && "open".equals(key)) keep = true;
            if ("ol".equals(tag) && "start".equals(key) && integer(value)) keep = true;
            if ("li".equals(tag) && "id".equals(key) && value.matches("miku-fn-[A-Za-z0-9_.:-]+")) keep = true;
            if ("input".equals(tag) && "type".equals(key) && "checkbox".equalsIgnoreCase(value)) keep = true;
            if ("input".equals(tag) && "disabled".equals(key)) keep = true;
            if ("input".equals(tag) && "checked".equals(key)) keep = true;
            if (!keep) { element.removeAttr(key); removed.add(key); }
        }
        if ("input".equals(tag) && (!"checkbox".equalsIgnoreCase(element.attr("type")) || !element.hasAttr("disabled"))) {
            Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED",
                    "An interactive or unsupported input element was removed.", "markdown", sourcePosition(element));
            element.remove();
            return;
        }
        if (!removed.isEmpty()) {
            java.util.Collections.sort(removed);
            Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED",
                    "Unsupported HTML attributes were removed: " + String.join(", ", removed) + ".",
                    "markdown", sourcePosition(element), java.util.Collections.<String, Object>singletonMap("count", removed.size()));
        }
    }

    private void replaceImage(Element element, ImageSourceIndex.Span imageSpan) {
        SourcePosition start = imageSpan == null ? sourcePosition(element) : imageSpan.start;
        SourcePosition end = imageSpan == null ? sourceEndPosition(element) : imageSpan.end;
        String src = element.attr("src");
        if (src.isEmpty()) {
            Diagnostics.add(diagnostics, "error", "E_IMAGE_URI", "Image source is missing.", "markdown", start, end);
            element.remove();
            return;
        }
        String alt = element.hasAttr("alt") ? element.attr("alt") : "";
        String title = element.hasAttr("title") ? element.attr("title") : null;
        String imageHtml = images.renderImage(alt, src, title, start, end);
        List<org.jsoup.nodes.Node> replacement = org.jsoup.parser.Parser.parseFragment(imageHtml, element.parent(), "");
        if (replacement.isEmpty() || !(replacement.get(0) instanceof Element)) {
            element.removeAttr("src");
            return;
        }
        Element rendered = (Element) replacement.get(0);
        if (rendered.hasAttr("src")) element.attr("src", rendered.attr("src"));
        else element.removeAttr("src");
    }

    private void replaceInlineSvg(Element svg) {
        String source = svg.outerHtml();
        if (!source.matches("(?is)^<svg[^>]*\\bxmlns\\s*=")) source = source.replaceFirst("(?i)^<svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"");
        String alt = svg.hasAttr("aria-label") ? svg.attr("aria-label") : svg.selectFirst("title") == null ? "" : svg.selectFirst("title").text();
        String data = "data:image/svg+xml;base64," + java.util.Base64.getEncoder().encodeToString(source.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String imageHtml = images.renderImage(alt, data, null, line(sourcePosition(svg)), column(sourcePosition(svg)));
        List<org.jsoup.nodes.Node> replacement = org.jsoup.parser.Parser.parseFragment(imageHtml, svg.parent(), "");
        if (replacement.isEmpty()) svg.remove();
        else svg.replaceWith(replacement.get(0));
    }

    private SourcePosition sourcePosition(org.jsoup.nodes.Node node) {
        org.jsoup.nodes.Range range = node.sourceRange();
        if (range == null || !range.isTracked() || !range.start().isTracked()) return null;
        return new SourcePosition(Math.max(1, lineOffset + range.start().lineNumber()), Math.max(1, range.start().columnNumber()));
    }
    private SourcePosition sourceEndPosition(org.jsoup.nodes.Node node) {
        org.jsoup.nodes.Range range = node.sourceRange();
        if (range == null || !range.isTracked() || !range.end().isTracked()) return null;
        return new SourcePosition(Math.max(1, lineOffset + range.end().lineNumber()), Math.max(1, range.end().columnNumber()));
    }
    private static int line(SourcePosition p) { return p == null ? 1 : p.getLine(); }
    private static int column(SourcePosition p) { return p == null ? 1 : p.getColumn(); }
    private static boolean positiveInteger(String value) { try { long n = Long.parseLong(value); return n > 0 && n <= 1_000_000_000L; } catch (RuntimeException ex) { return false; } }
    private static boolean integer(String value) { try { Long.parseLong(value); return true; } catch (RuntimeException ex) { return false; } }
    private static boolean isAlignment(String value) { return "left".equalsIgnoreCase(value) || "center".equalsIgnoreCase(value) || "right".equalsIgnoreCase(value); }

    private boolean consumeDiagnosedUnsafeLink(String href) {
        String key = href == null ? "" : href.trim();
        Integer count = diagnosedUnsafeLinks.get(key);
        if (count == null || count == 0) return false;
        if (count == 1) diagnosedUnsafeLinks.remove(key);
        else diagnosedUnsafeLinks.put(key, count - 1);
        return true;
    }

    private void collectUnsafeLinks(Node root) {
        for (Node node : root.getDescendants()) {
            if (!(node instanceof Link)) continue;
            String href = ((Link) node).getUrl().toString();
            if (ArticleSanitizer.isSafeLink(href)) continue;
            Integer count = diagnosedUnsafeLinks.get(href);
            diagnosedUnsafeLinks.put(href, count == null ? 1 : count + 1);
            com.vladsch.flexmark.util.misc.Pair<Integer, Integer> location = node.lineColumnAtStart();
            Diagnostics.add(diagnostics, "warning", "W_LINK_REMOVED",
                    "A link with an unsafe or unsupported URL was removed.", "markdown",
                    new SourcePosition(Math.max(1, lineOffset + location.getFirst()), Math.max(1, location.getSecond())));
        }
    }

    private static Map<Integer, String> collectFootnoteLabels(Node root) {
        Map<Integer, String> labels = new LinkedHashMap<Integer, String>();
        for (Node node : root.getDescendants()) {
            if (node instanceof FootnoteBlock) {
                FootnoteBlock block = (FootnoteBlock) node;
                if (block.isReferenced()) labels.put(block.getFootnoteOrdinal(), block.getText().toString().trim());
            }
        }
        return labels;
    }

    private String adaptFootnotes(String html, Map<Integer, String> labels) {
        String open = "<div class=\"footnotes\">";
        int container = html.indexOf(open);
        if (container < 0) return html;

        Matcher references = Pattern.compile(
                "<sup id=\"fnref-([0-9]+)(?:-([0-9]+))?\"><a class=\"footnote-ref\" href=\"#fn-\\1\">([0-9]+)</a></sup>")
                .matcher(html.substring(0, container));
        StringBuffer body = new StringBuffer();
        while (references.find()) {
            String label = labels.get(Integer.parseInt(references.group(1)));
            if (label == null || label.isEmpty()) continue;
            String id = footnoteReferenceId(label, references.group(2));
            String replacement = "<sup><a href=\"#miku-fn-" + HtmlEscape.attribute(label) + "\" id=\"" + id
                    + "\" aria-describedby=\"miku-footnote-label\">" + references.group(3) + "</a></sup>";
            references.appendReplacement(body, Matcher.quoteReplacement(replacement));
        }
        references.appendTail(body);

        String footnotes = html.substring(container);
        Matcher targets = Pattern.compile("<li id=\"fn-([0-9]+)\">").matcher(footnotes);
        StringBuffer rewritten = new StringBuffer();
        while (targets.find()) {
            String label = labels.get(Integer.parseInt(targets.group(1)));
            if (label == null || label.isEmpty()) continue;
            targets.appendReplacement(rewritten, Matcher.quoteReplacement("<li id=\"miku-fn-" + HtmlEscape.attribute(label) + "\">"));
        }
        targets.appendTail(rewritten);

        Matcher backReferences = Pattern.compile(
                "<a href=\"#fnref-([0-9]+)(?:-([0-9]+))?\" class=\"footnote-backref\">.*?</a>").matcher(rewritten);
        StringBuffer labeled = new StringBuffer();
        while (backReferences.find()) {
            String ordinal = backReferences.group(1);
            String label = labels.get(Integer.parseInt(ordinal));
            if (label == null || label.isEmpty()) continue;
            String repeat = backReferences.group(2);
            int occurrence = repeat == null ? 1 : Integer.parseInt(repeat) + 1;
            String suffix = occurrence == 1 ? "" : "-" + occurrence;
            String marker = occurrence == 1 ? "↩" : "↩<sup>" + occurrence + "</sup>";
            backReferences.appendReplacement(labeled, Matcher.quoteReplacement(
                    "<a href=\"#" + footnoteReferenceId(label, repeat) + "\" aria-label=\"Back to reference "
                    + ordinal + suffix + "\">" + marker + "</a>"));
        }
        backReferences.appendTail(labeled);
        Matcher inlineBackReferences = Pattern.compile(
                "</p>((?:\\s*<a href=\"#miku-fnref-[^\"]+\" aria-label=\"Back to reference [0-9-]+\">.*?</a>)+)").matcher(labeled);
        StringBuffer inlineFootnotes = new StringBuffer();
        while (inlineBackReferences.find()) {
            String links = inlineBackReferences.group(1).trim().replaceAll("</a>\\s*<a ", "</a> <a ");
            inlineBackReferences.appendReplacement(inlineFootnotes, Matcher.quoteReplacement(" " + links + "</p>"));
        }
        inlineBackReferences.appendTail(inlineFootnotes);
        html = body.toString() + inlineFootnotes;

        container = html.indexOf(open);
        String footnoteContent = html.substring(container + open.length())
                .replaceFirst("(?is)^\\s*<hr\\s*/?>\\s*", "");
        html = html.substring(0, container) + "<h2>Footnotes</h2>\n" + footnoteContent;
        int close = html.lastIndexOf("</div>");
        if (close >= 0) html = html.substring(0, close) + html.substring(close + "</div>".length());
        Diagnostics.add(diagnostics, "warning", "W_HTML_SANITIZED",
                "An unsupported HTML tag was unwrapped: section.", null, null);
        return html;
    }

    private static String footnoteReferenceId(String label, String repeat) {
        return "miku-fnref-" + HtmlEscape.attribute(label) + (repeat == null ? "" : "-" + (Integer.parseInt(repeat) + 1));
    }

    private static String normalizeGeneratedHtml(String html) {
        String result = html.replace("<hr />", "<hr>");
        Matcher tables = Pattern.compile("(?is)<table\\b[^>]*>.*?</table>").matcher(result);
        StringBuffer compactTables = new StringBuffer();
        while (tables.find()) {
            tables.appendReplacement(compactTables, Matcher.quoteReplacement(tables.group().replaceAll(">\\s+<", "><")));
        }
        tables.appendTail(compactTables);
        result = compactTables.toString();
        Matcher alignments = Pattern.compile("(?i)(<(?:td|th)\\b[^>]*?)\\s+align=\"(left|center|right)\"", Pattern.CASE_INSENSITIVE).matcher(result);
        StringBuffer aligned = new StringBuffer();
        while (alignments.find()) {
            alignments.appendReplacement(aligned, Matcher.quoteReplacement(alignments.group(1) + " data-miku-align=\""
                    + alignments.group(2).toLowerCase(java.util.Locale.ROOT) + "\""));
        }
        alignments.appendTail(aligned);
        return aligned.toString();
    }

    private static String assignHeadingIds(String html, List<DocumentStructure.Heading> headings) {
        Matcher matcher = HEADING.matcher(html);
        StringBuffer result = new StringBuffer();
        Set<String> used = new HashSet<String>();
        while (matcher.find()) {
            int level = Integer.parseInt(matcher.group(1));
            String contents = matcher.group(2);
            String text = Jsoup.parseBodyFragment(contents).text().trim();
            String slug = Slug.slugify(text);
            String base = "miku-h-" + slug;
            String id = base;
            int suffix = 2;
            while (!used.add(id)) id = base + "-" + suffix++;
            headings.add(new DocumentStructure.Heading(level, text, slug, id));
            String replacement = "<h" + level + " id=\"" + HtmlEscape.attribute(id) + "\">" + contents + "</h" + level + ">";
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
