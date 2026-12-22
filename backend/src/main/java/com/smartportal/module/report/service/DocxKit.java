package com.smartportal.module.report.service;

import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Word（.docx）读取与生成，不依赖第三方库。
 * <ul>
 *   <li>读取：提取模板正文的段落与样式，整理成文字大纲，供模型参照</li>
 *   <li>生成：沿用模板中的样式、字体、页眉页脚与页面设置，只替换正文；没有模板时使用内置的简洁版式</li>
 * </ul>
 * 正文内容由 Markdown 解析而来，支持标题、段落、列表、表格与加粗。
 */
@Component
public class DocxKit {

    /** 模板信息：文件名、文字大纲、原文件、样式名到样式编号的映射 */
    public record Template(String fileName, List<String> outline, byte[] bytes, Map<String, String> styleIds) {
        public String styleId(String styleName) {
            return styleIds.get(styleName.toLowerCase(Locale.ROOT));
        }
    }

    private static final Pattern P = Pattern.compile("<w:p(?:\\s[^>]*)?>.*?</w:p>|<w:p(?:\\s[^>]*)?/>", Pattern.DOTALL);
    private static final Pattern P_STYLE = Pattern.compile("<w:pStyle\\s+w:val=\"([^\"]+)\"");
    private static final Pattern TEXT = Pattern.compile("<w:t(?:\\s[^>]*)?>(.*?)</w:t>|<w:tab\\s*/>|<w:br\\s*/>", Pattern.DOTALL);
    private static final Pattern STYLE = Pattern.compile("<w:style\\b[^>]*\\bw:styleId=\"([^\"]+)\"[^>]*>(.*?)</w:style>", Pattern.DOTALL);
    private static final Pattern STYLE_NAME = Pattern.compile("<w:name\\s+w:val=\"([^\"]+)\"");
    private static final Pattern SECT = Pattern.compile("<w:sectPr\\b[^>]*>.*?</w:sectPr>|<w:sectPr\\b[^>]*/>", Pattern.DOTALL);
    private static final int MAX_OUTLINE_PARAGRAPHS = 150;
    private static final int MAX_OUTLINE_CHARS = 6000;

    // ---------- 读取模板 ----------

    public Template read(byte[] docx, String fileName) {
        Map<String, byte[]> parts = unzip(docx);
        byte[] doc = parts.get("word/document.xml");
        if (doc == null) {
            throw new IllegalArgumentException("不是有效的 Word 文档");
        }
        Map<String, String> styleIds = new LinkedHashMap<>();
        Map<String, String> styleNames = new LinkedHashMap<>();
        byte[] styles = parts.get("word/styles.xml");
        if (styles != null) {
            Matcher m = STYLE.matcher(new String(styles, StandardCharsets.UTF_8));
            while (m.find()) {
                Matcher n = STYLE_NAME.matcher(m.group(2));
                if (n.find()) {
                    String name = n.group(1).toLowerCase(Locale.ROOT);
                    styleIds.putIfAbsent(name, m.group(1));
                    // 中文版 Word 的样式编号多为数字（如 2 表示“标题 1”），判断标题层级必须按样式名称
                    styleNames.putIfAbsent(m.group(1), name);
                }
            }
        }
        return new Template(fileName, outline(new String(doc, StandardCharsets.UTF_8), styleNames), docx, styleIds);
    }

    /** 是否为有效的 docx（zip 包中含 word/document.xml） */
    public boolean looksLikeDocx(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            return false;
        }
        try {
            return unzip(bytes).containsKey("word/document.xml");
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** 把正文整理成文字大纲：标题标注层级，列表项加圆点，其余段落原样输出 */
    static List<String> outline(String xml, Map<String, String> styleNames) {
        List<String> lines = new ArrayList<>();
        int chars = 0;
        Matcher m = P.matcher(xml);
        while (m.find() && lines.size() < MAX_OUTLINE_PARAGRAPHS && chars < MAX_OUTLINE_CHARS) {
            String p = m.group();
            String text = paragraphText(p);
            if (text.isBlank()) {
                continue;
            }
            Matcher s = P_STYLE.matcher(p);
            String style = "";
            if (s.find()) {
                // 先按样式编号找到样式名称，找不到时才把编号本身当作样式名
                style = styleNames.getOrDefault(s.group(1), s.group(1)).toLowerCase(Locale.ROOT);
            }
            String label = headingLabel(style);
            boolean bullet = label.isEmpty() && p.contains("<w:numPr");
            String line = label.isEmpty() ? (bullet ? "• " : "") + text : label + text;
            lines.add(line);
            chars += line.length();
        }
        return lines;
    }

    /** 根据样式名或编号判断标题层级（heading 1 / 标题 1 / Heading1 / 1 等写法都兼容） */
    private static String headingLabel(String style) {
        String s = style.replace(" ", "").replace("_", "").replace("-", "");
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.equals("title") || lower.equals("标题") || lower.equals("subtitle")) {
            return "【文档标题】";
        }
        Matcher m = Pattern.compile("(?:heading|标题)([1-6])$").matcher(lower);
        if (m.find()) {
            return "【" + cn(Integer.parseInt(m.group(1))) + "级标题】";
        }
        if (s.matches("[1-6]")) {
            return "【" + cn(Integer.parseInt(s)) + "级标题】";
        }
        return "";
    }

    private static String cn(int n) {
        String[] c = {"零", "一", "二", "三", "四", "五", "六"};
        return c[Math.max(0, Math.min(6, n))];
    }

    private static String paragraphText(String p) {
        StringBuilder sb = new StringBuilder();
        Matcher t = TEXT.matcher(p);
        while (t.find()) {
            if (t.group().startsWith("<w:tab")) {
                sb.append('\t');
            } else if (t.group().startsWith("<w:br")) {
                sb.append('\n');
            } else {
                sb.append(unescape(t.group(1)));
            }
        }
        return sb.toString().trim();
    }

    // ---------- 生成文档 ----------

    /** 用模板版式生成；template 为 null 时使用内置版式 */
    public byte[] build(String markdown, Template template) {
        List<Block> blocks = parseMarkdown(markdown);
        String body = toXml(blocks, template);
        Map<String, byte[]> parts;
        if (template != null) {
            parts = unzip(template.bytes());
        } else {
            parts = defaultParts();
        }
        String document = new String(parts.get("word/document.xml"), StandardCharsets.UTF_8);
        // 保留模板的页面设置（纸张、页边距、页眉页脚）：正文末尾的 sectPr 原样带走
        String sect = "";
        Matcher m = SECT.matcher(document);
        while (m.find()) {
            sect = m.group();
        }
        String start = document.substring(0, document.indexOf("<w:body>") + "<w:body>".length());
        String xml = start + body + sect + "</w:body></w:document>";
        parts.put("word/document.xml", xml.getBytes(StandardCharsets.UTF_8));
        return zip(parts);
    }

    // ---------- 文档结构 ----------

    sealed interface Block permits Heading, Paragraph, ListItem, Table {
    }

    record Heading(int level, String text) implements Block {
    }

    record Paragraph(String text) implements Block {
    }

    record ListItem(boolean ordered, int indent, String text) implements Block {
    }

    record Table(List<List<String>> rows) implements Block {
        int cols() {
            return rows.isEmpty() ? 0 : rows.get(0).size();
        }
    }

    private static final Pattern H = Pattern.compile("^(#{1,6})\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern UL = Pattern.compile("^\\s*[-*+]\\s+(.*)$");
    private static final Pattern OL = Pattern.compile("^\\s*\\d+[.、)]\\s+(.*)$");
    private static final Pattern ROW = Pattern.compile("^\\|(.*)\\|?\\s*$");
    private static final Pattern SEP = Pattern.compile("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$");

    /** 解析 Markdown 子集：标题、段落、有序/无序列表、表格 */
    static List<Block> parseMarkdown(String markdown) {
        List<Block> blocks = new ArrayList<>();
        List<String> lines = List.of((markdown == null ? "" : markdown).replace("\r\n", "\n").split("\n", -1));
        int i = 0;
        StringBuilder para = new StringBuilder();
        while (i < lines.size()) {
            String line = lines.get(i);
            String trimmed = line.strip();
            Matcher h = H.matcher(trimmed);
            Matcher ul = UL.matcher(line);
            Matcher ol = OL.matcher(line);
            if (trimmed.isEmpty()) {
                flushPara(blocks, para);
                i++;
                continue;
            }
            if (h.matches()) {
                flushPara(blocks, para);
                blocks.add(new Heading(h.group(1).length(), clean(h.group(2))));
            } else if (ROW.matcher(trimmed).matches() && i + 1 < lines.size() && SEP.matcher(lines.get(i + 1).strip()).matches()) {
                flushPara(blocks, para);
                List<List<String>> rows = new ArrayList<>();
                rows.add(cells(trimmed));
                i++;
                while (i + 1 < lines.size() && ROW.matcher(lines.get(i + 1).strip()).matches()) {
                    i++;
                    rows.add(cells(lines.get(i).strip()));
                }
                blocks.add(new Table(rows));
            } else if (ul.matches()) {
                flushPara(blocks, para);
                blocks.add(new ListItem(false, indent(line), clean(ul.group(1))));
            } else if (ol.matches()) {
                flushPara(blocks, para);
                blocks.add(new ListItem(true, indent(line), clean(ol.group(1))));
            } else if (trimmed.startsWith("```")) {
                // 代码块按原样段落输出
                flushPara(blocks, para);
                i++;
                StringBuilder code = new StringBuilder();
                while (i < lines.size() && !lines.get(i).strip().startsWith("```")) {
                    code.append(lines.get(i)).append('\n');
                    i++;
                }
                blocks.add(new Paragraph(code.toString().strip()));
            } else {
                // 中文段落内的换行直接拼接，不额外加空格
                if (para.length() > 0 && endsWithAscii(para) && startsWithAscii(trimmed)) {
                    para.append(' ');
                }
                para.append(trimmed);
            }
            i++;
        }
        flushPara(blocks, para);
        return blocks;
    }

    private static void flushPara(List<Block> blocks, StringBuilder para) {
        if (para.length() > 0) {
            blocks.add(new Paragraph(para.toString()));
            para.setLength(0);
        }
    }

    private static boolean endsWithAscii(StringBuilder sb) {
        return sb.charAt(sb.length() - 1) < 128;
    }

    private static boolean startsWithAscii(String s) {
        return s.charAt(0) < 128;
    }

    private static int indent(String line) {
        return Math.min(2, (line.length() - line.stripLeading().length()) / 2);
    }

    private static List<String> cells(String row) {
        List<String> out = new ArrayList<>();
        Matcher m = ROW.matcher(row);
        String inner = m.matches() ? m.group(1) : row;
        for (String c : inner.split("\\|", -1)) {
            out.add(clean(c.strip()));
        }
        return out;
    }

    /** 去掉行内标记中的斜体与行内代码，保留文字（加粗标记留给 run() 处理） */
    static String clean(String s) {
        return s.replace("`", "").replaceAll("(?<![*\\w])\\*([^*]+)\\*(?![*\\w])", "$1").strip();
    }

    // ---------- XML ----------

    private String toXml(List<Block> blocks, Template template) {
        StringBuilder sb = new StringBuilder();
        int titleUsed = 0;
        int ordinal = 0;
        for (Block b : blocks) {
            if (b instanceof Heading h) {
                boolean title = h.level() == 1 && titleUsed++ == 0;
                sb.append(heading(h, title, template));
                ordinal = 0;
            } else if (b instanceof Paragraph p) {
                sb.append(para(styleId(template, "Normal"), p.text(), null));
                ordinal = 0;
            } else if (b instanceof ListItem li) {
                // 有序列表连续编号；遇到其他内容后重新从 1 开始
                ordinal = li.ordered() ? ordinal + 1 : 0;
                sb.append(listItem(li, ordinal, template));
            } else if (b instanceof Table t) {
                sb.append(table(t, template));
                ordinal = 0;
            }
        }
        if (sb.length() == 0) {
            sb.append(para(styleId(template, "Normal"), "", null));
        }
        return sb.toString();
    }

    private String heading(Heading h, boolean title, Template t) {
        String level = String.valueOf(Math.min(3, h.level()));
        String name = title ? "Title" : "heading " + level;
        String own = t == null ? null : t.styleId(name);
        if (own != null) {
            return para(own, h.text(), null);
        }
        if (t == null) {
            return para(title ? "Title" : "Heading" + level, h.text(), null);
        }
        // 模板里没有对应样式：直接设置字号与加粗
        int halfPoints = title ? 36 : (h.level() == 1 ? 32 : h.level() == 2 ? 28 : 24);
        String jc = title ? "<w:jc w:val=\"center\"/>" : "";
        return "<w:p><w:pPr>" + jc + "<w:spacing w:before=\"240\" w:after=\"120\"/></w:pPr>" + run(h.text(), "<w:b/><w:sz w:val=\"" + halfPoints + "\"/>") + "</w:p>";
    }

    private String listItem(ListItem li, int ordinal, Template t) {
        String marker = li.ordered() ? ordinal + ". " : "• ";
        int left = 420 + 420 * li.indent();
        String ppr = "<w:pStyle w:val=\"" + styleId(t, "Normal") + "\"/>"
                + "<w:ind w:left=\"" + left + "\" w:hanging=\"240\"/><w:spacing w:after=\"60\"/>";
        return "<w:p><w:pPr>" + ppr + "</w:pPr>" + run(marker + li.text(), null) + "</w:p>";
    }

    private String table(Table table, Template t) {
        int cols = Math.max(1, table.cols());
        StringBuilder sb = new StringBuilder();
        sb.append("<w:tbl><w:tblPr><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblBorders>");
        for (String side : new String[]{"top", "left", "bottom", "right", "insideH", "insideV"}) {
            sb.append("<w:").append(side).append(" w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"BFBFBF\"/>");
        }
        sb.append("</w:tblBorders><w:tblCellMar><w:left w:w=\"100\" w:type=\"dxa\"/><w:right w:w=\"100\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr>");
        for (int r = 0; r < table.rows().size(); r++) {
            List<String> row = table.rows().get(r);
            sb.append("<w:tr>");
            for (int c = 0; c < cols; c++) {
                String text = c < row.size() ? row.get(c) : "";
                String shading = r == 0 ? "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F2F2F2\"/>" : "";
                String rpr = r == 0 ? "<w:rPr><w:b/></w:rPr>" : null;
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"" + (5000 / cols) + "\" w:type=\"pct\"/>").append(shading).append("</w:tcPr>");
                sb.append(para(styleId(t, "Normal"), text, r == 0 ? "<w:b/>" : null));
                sb.append("</w:tc>");
            }
            sb.append("</w:tr>");
        }
        sb.append("</w:tbl>");
        // 表格后留一个空段落，避免表格紧贴下一段
        sb.append(para(styleId(t, "Normal"), "", null));
        return sb.toString();
    }

    private String para(String styleId, String text, String extraRpr) {
        return "<w:p><w:pPr><w:pStyle w:val=\"" + styleId + "\"/></w:pPr>" + run(text, extraRpr) + "</w:p>";
    }

    /** 输出一个段落内的文字：按加粗标记拆成多个片段，换行转为软回车 */
    String run(String text, String extraRpr) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String piece : text.split("(\\*\\*[^*]+\\*\\*)", -1)) {
            boolean bold = piece.length() > 4 && piece.startsWith("**") && piece.endsWith("**");
            String content = bold ? piece.substring(2, piece.length() - 2) : piece;
            String rpr = "";
            if (bold) {
                rpr += "<w:b/>";
            }
            if (extraRpr != null) {
                rpr += extraRpr;
            }
            String open = rpr.isEmpty() ? "" : "<w:rPr>" + rpr + "</w:rPr>";
            for (String seg : content.split("\n", -1)) {
                if (!sb.isEmpty()) {
                    sb.append("<w:r>").append(open).append("<w:br/></w:r>");
                }
                sb.append("<w:r>").append(open).append("<w:t xml:space=\"preserve\">").append(escape(seg)).append("</w:t></w:r>");
            }
        }
        return sb.toString();
    }

    private String styleId(Template t, String name) {
        String id = t == null ? null : t.styleId(name);
        return id != null ? id : "Normal";
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }

    // ---------- zip ----------

    private static Map<String, byte[]> unzip(byte[] bytes) {
        Map<String, byte[]> parts = new LinkedHashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                parts.put(e.getName(), zin.readAllBytes());
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("无法读取文件", e);
        }
        return parts;
    }

    private static byte[] zip(Map<String, byte[]> parts) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            for (Map.Entry<String, byte[]> e : parts.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException("生成 Word 文件失败", e);
        }
        return bos.toByteArray();
    }

    // ---------- 内置版式 ----------

    private static Map<String, byte[]> defaultParts() {
        Map<String, byte[]> parts = new LinkedHashMap<>();
        parts.put("[Content_Types].xml", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "</Types>").getBytes(StandardCharsets.UTF_8));
        parts.put("_rels/.rels", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "</Relationships>").getBytes(StandardCharsets.UTF_8));
        parts.put("word/_rels/document.xml.rels", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>").getBytes(StandardCharsets.UTF_8));
        parts.put("word/styles.xml", DEFAULT_STYLES.getBytes(StandardCharsets.UTF_8));
        parts.put("word/document.xml", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body></w:body></w:document>")
                .getBytes(StandardCharsets.UTF_8));
        return parts;
    }

    private static final String DEFAULT_STYLES = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:docDefaults>
                <w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="微软雅黑"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr></w:rPrDefault>
                <w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="360" w:lineRule="auto"/></w:pPr></w:pPrDefault>
              </w:docDefaults>
              <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>
              <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
                <w:pPr><w:jc w:val="center"/><w:spacing w:before="240" w:after="360"/></w:pPr>
                <w:rPr><w:b/><w:sz w:val="36"/><w:szCs w:val="36"/></w:rPr></w:style>
              <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
                <w:pPr><w:keepNext/><w:spacing w:before="280" w:after="120"/><w:outlineLvl w:val="0"/></w:pPr>
                <w:rPr><w:b/><w:color w:val="1F3864"/><w:sz w:val="30"/><w:szCs w:val="30"/></w:rPr></w:style>
              <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
                <w:pPr><w:keepNext/><w:spacing w:before="200" w:after="80"/><w:outlineLvl w:val="1"/></w:pPr>
                <w:rPr><w:b/><w:color w:val="2E5496"/><w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr></w:style>
              <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/>
                <w:pPr><w:keepNext/><w:spacing w:before="160" w:after="60"/><w:outlineLvl w:val="2"/></w:pPr>
                <w:rPr><w:b/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr></w:style>
            </w:styles>
            """;
}
