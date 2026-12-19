package com.swiftwords.app;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 生成一个带样式的 .xlsx 错题本，不依赖第三方库。含「单词原型抽查表」与「变形抽查」两个工作表。 */
public final class WrongBookExporter {

    public static class Row {
        public final String word;
        public final String correctMeaning;
        public final String example;
        public final String wrongMeanings;
        public final int correctCount;
        public final int wrongCount;
        public final int skippedCount;
        public final boolean base;

        public Row(String word, String correctMeaning, String wrongMeanings,
                   int correctCount, int wrongCount, int skippedCount) {
            this(word, correctMeaning, "", wrongMeanings, correctCount, wrongCount, skippedCount, true);
        }

        public Row(String word, String correctMeaning, String example, String wrongMeanings,
                   int correctCount, int wrongCount, int skippedCount, boolean base) {
            this.word = word == null ? "" : word;
            this.correctMeaning = correctMeaning == null ? "" : correctMeaning;
            this.example = example == null ? "" : example;
            this.wrongMeanings = wrongMeanings == null ? "" : wrongMeanings;
            this.correctCount = correctCount;
            this.wrongCount = wrongCount;
            this.skippedCount = skippedCount;
            this.base = base;
        }
    }

    private WrongBookExporter() {
    }

    /** 从历史记录 detail 文本里统计每个单词的正确/错误/不会次数。 */
    public static Map<String, int[]> countDetails(List<String> details) {
        Map<String, int[]> counts = new HashMap<>();
        if (details == null) return counts;
        for (String detail : details) {
            if (detail == null) continue;
            for (String line : detail.split("\n")) {
                String text = line.trim();
                if (text.isEmpty()) continue;
                if (text.endsWith(" 正确")) {
                    add(counts, text.substring(0, text.length() - 3).trim(), 1, 0, 0);
                } else if (text.contains(" 错误：")) {
                    int idx = text.indexOf(" 错误：");
                    add(counts, text.substring(0, idx).trim(), 0, 1, 0);
                } else if (text.endsWith(" 不会")) {
                    add(counts, text.substring(0, text.length() - 3).trim(), 0, 0, 1);
                }
            }
        }
        return counts;
    }

    private static void add(Map<String, int[]> counts, String word,
                            int correct, int wrong, int skipped) {
        if (word.isEmpty()) return;
        int[] values = counts.get(word);
        if (values == null) {
            values = new int[3];
            counts.put(word, values);
        }
        values[0] += correct;
        values[1] += wrong;
        values[2] += skipped;
    }

    /** 构建权重高于阈值的单词行，并从历史里统计正确/错误/不会次数。 */
    public static List<Row> buildRows(Db db, double threshold) {
        List<Row> rows = new ArrayList<>();
        if (db == null) return rows;
        List<Word> words = db.wordsAboveWeight(threshold);
        if (words.isEmpty()) return rows;
        List<String> details = new ArrayList<>();
        for (Db.HistoryRecord h : db.history()) details.add(h.detail);
        Map<String, int[]> counts = countDetails(details);
        for (Word w : words) {
            int[] c = counts.get(w.word);
            StringBuilder wrong = new StringBuilder();
            for (String s : w.wrongInputs) {
                if (s == null || s.trim().isEmpty()) continue;
                if (wrong.length() > 0) wrong.append('\n');
                wrong.append(s.trim());
            }
            rows.add(new Row(w.word, w.meaningDisplay(), w.example,
                    wrong.toString(), c == null ? 0 : c[0], c == null ? 0 : c[1],
                    c == null ? 0 : c[2], w.isBase));
        }
        return rows;
    }

    /** 写出双工作表 xlsx：表一原形抽查、表二变形抽查。 */
    public static void write(OutputStream output, List<Row> rows) throws IOException {
        List<Row> base = new ArrayList<>();
        List<Row> variant = new ArrayList<>();
        if (rows != null) {
            for (Row r : rows) {
                if (r == null) continue;
                if (r.base) base.add(r); else variant.add(r);
            }
        }
        ZipOutputStream zip = new ZipOutputStream(output);
        put(zip, "[Content_Types].xml", contentTypes());
        put(zip, "_rels/.rels", rootRels());
        put(zip, "xl/workbook.xml", workbook());
        put(zip, "xl/_rels/workbook.xml.rels", workbookRels());
        put(zip, "xl/styles.xml", styles());
        put(zip, "xl/worksheets/sheet1.xml", sheet("单词原型抽查表", base));
        put(zip, "xl/worksheets/sheet2.xml", sheet("变形抽查", variant));
        zip.finish();
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String contentTypes() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>";
    }

    private static String rootRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private static String workbook() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
                + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets>"
                + "<sheet name=\"单词原型抽查表\" sheetId=\"1\" r:id=\"rId1\"/>"
                + "<sheet name=\"变形抽查\" sheetId=\"2\" r:id=\"rId2\"/>"
                + "</sheets></workbook>";
    }

    private static String workbookRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet2.xml\"/>"
                + "<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>";
    }

    private static String styles() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"5\">"
                + "<font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><color rgb=\"FFFFFFFF\"/><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><color rgb=\"FFC00000\"/><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><strike/><color rgb=\"FF000000\"/><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><i/><color rgb=\"FF7B8398\"/><sz val=\"9\"/><name val=\"Calibri\"/></font>"
                + "</fonts>"
                + "<fills count=\"3\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF3F4FA8\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"2\">"
                + "<border><left/><right/><top/><bottom/><diagonal/></border>"
                + "<border><left style=\"thin\"><color rgb=\"FFD9DCEF\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FFD9DCEF\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FFD9DCEF\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FFD9DCEF\"/></bottom><diagonal/></border>"
                + "</borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"8\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"
                + "<xf numFmtId=\"0\" fontId=\"4\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
    }

    private static String sheet(String title, List<Row> rows) {
        List<Row> list = rows == null ? new ArrayList<>() : rows;
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
                .append("<sheetViews><sheetView workbookViewId=\"0\">")
                .append("<pane ySplit=\"2\" topLeftCell=\"A3\" activePane=\"bottomLeft\" state=\"frozen\"/>")
                .append("</sheetView></sheetViews>")
                .append("<sheetFormatPr defaultRowHeight=\"16\"/>")
                .append("<cols>")
                .append("<col min=\"1\" max=\"1\" width=\"18\" customWidth=\"1\"/>")
                .append("<col min=\"2\" max=\"2\" width=\"34\" customWidth=\"1\"/>")
                .append("<col min=\"3\" max=\"3\" width=\"42\" customWidth=\"1\"/>")
                .append("<col min=\"4\" max=\"4\" width=\"30\" customWidth=\"1\"/>")
                .append("<col min=\"5\" max=\"7\" width=\"10\" customWidth=\"1\"/>")
                .append("</cols><sheetData>");

        sb.append("<row r=\"1\" ht=\"24\" customHeight=\"1\">")
                .append(cell("A1", 1, "速记单词 · 错题本 · " + title + "（仅权重 > 0.5）"))
                .append("</row>");
        sb.append("<row r=\"2\" ht=\"21\" customHeight=\"1\">")
                .append(cell("A2", 2, "单词"))
                .append(cell("B2", 2, "正确翻译"))
                .append(cell("C2", 2, "例句"))
                .append(cell("D2", 2, "错写翻译"))
                .append(cell("E2", 2, "正确次数"))
                .append(cell("F2", 2, "错误次数"))
                .append(cell("G2", 2, "不会次数"))
                .append("</row>");

        int rowNumber = 3;
        for (Row row : list) {
            int lines = Math.max(1, Math.max(lineCount(row.correctMeaning),
                    Math.max(lineCount(row.example), lineCount(row.wrongMeanings))));
            int height = Math.min(150, Math.max(22, 15 * lines + 6));
            sb.append("<row r=\"").append(rowNumber).append("\" ht=\"").append(height)
                    .append("\" customHeight=\"1\">")
                    .append(cell("A" + rowNumber, 5, row.word))
                    .append(cell("B" + rowNumber, 3, row.correctMeaning))
                    .append(cell("C" + rowNumber, 5, row.example))
                    .append(cell("D" + rowNumber, 4, row.wrongMeanings))
                    .append(countCell("E" + rowNumber, row.correctCount))
                    .append(countCell("F" + rowNumber, row.wrongCount))
                    .append(countCell("G" + rowNumber, row.skippedCount))
                    .append("</row>");
            rowNumber++;
        }

        int noteRow = rowNumber + 1;
        sb.append("<row r=\"").append(noteRow).append("\" ht=\"26\" customHeight=\"1\">")
                .append(cell("A" + noteRow, 7,
                        "说明：错误次数不含“我不会”；“不会次数”单独统计；错写翻译为空表示当时选择了“我不会”。"))
                .append("</row>");

        sb.append("</sheetData>")
                .append("<mergeCells count=\"2\">")
                .append("<mergeCell ref=\"A1:G1\"/>")
                .append("<mergeCell ref=\"A").append(noteRow).append(":G").append(noteRow).append("\"/>")
                .append("</mergeCells>")
                .append("</worksheet>");
        return sb.toString();
    }

    private static String cell(String ref, int style, String text) {
        return "<c r=\"" + ref + "\" s=\"" + style + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">"
                + escape(text) + "</t></is></c>";
    }

    private static String countCell(String ref, int value) {
        return "<c r=\"" + ref + "\" s=\"6\"><v>" + value + "</v></c>";
    }

    private static int lineCount(String text) {
        if (text == null || text.isEmpty()) return 1;
        int lines = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') lines++;
        }
        return lines + Math.max(0, text.length() / 40);
    }

    private static String escape(String s) {
        if (s == null) return "";
        String v = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;")
                .replace("\r\n", "\n").replace("\r", "\n");
        return v.replace("\n", "&#10;");
    }
}
