package jp.igapyon.mikumd2html.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ThemeTest {
    @Test void rendersSelectedThemeWithoutPicker() {
        for (String theme : new String[] { "default", "ember", "harbor", "tint" }) {
            ConvertOptions options = new ConvertOptions();
            options.setTheme(theme);
            ConvertResult result = new MarkdownConverter().convert("# Hello", "test.md", options);
            assertTrue(result.isSuccess());
            String html = result.getHtml();
            assertFalse(html.contains("theme-picker"));
            for (String override : new String[] { "ember", "harbor", "tint" }) {
                assertEquals(theme.equals(override), html.contains("[data-miku-theme=\"" + override + "\"]"), override);
            }
            if ("default".equals(theme)) {
                assertFalse(html.contains("<html lang=\"ja\" data-miku-theme="));
            } else {
                assertTrue(html.contains("<html lang=\"ja\" data-miku-theme=\"" + theme + "\">"));
            }
        }
    }

    @Test void rejectsInvalidTheme() {
        ConvertOptions options = new ConvertOptions();
        options.setTheme("invalid");
        assertFalse(new MarkdownConverter().convert("# Hello", "test.md", options).isSuccess());
    }
}
