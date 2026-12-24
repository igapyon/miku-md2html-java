// Bundled at development time with the pinned upstream grammars.
const encoder = new TextEncoder();
let remaining = 1024 * 1024;
for (const code of document.querySelectorAll('article pre > code[data-miku-code-language]')) {
  const language = code.dataset.mikuCodeLanguage;
  const text = code.textContent;
  const bytes = encoder.encode(text).length;
  if (bytes > 256 * 1024 || bytes > remaining) continue;
  remaining -= bytes;
  try {
    const result = hl.highlight(text, { language: language === 'html' ? 'xml' : language, ignoreIllegals: true });
    if (result.errorRaised) continue;
    const template = document.createElement('template');
    template.innerHTML = result.value;
    if (template.content.textContent !== text) continue;
    if ([...template.content.querySelectorAll('*')].some(element =>
      element.localName !== 'span' || element.attributes.length !== 1 || !element.hasAttribute('class') ||
      [...element.classList].some(token => !/^[A-Za-z_][A-Za-z0-9_-]{0,63}$/.test(token)))) continue;
    code.replaceChildren(template.content);
    code.classList.add('miku-md2html-highlight', 'language-' + language);
  } catch {
    // The original code remains readable when tokenization fails.
  }
}
