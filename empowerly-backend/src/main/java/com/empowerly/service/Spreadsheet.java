package com.empowerly.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a plain Excel file. Text is always stored as text, so a name starting with = never runs as a formula. */
final class Spreadsheet {

    /** @param table the first row is a heading that stays in view, and the last row holds the totals */
    record Sheet(String name, List<List<Object>> rows, boolean table) {
    }

    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PACKAGE = "http://schemas.openxmlformats.org/package/2006/";
    private static final String TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
    private static final int BOLD = 1, DECIMAL = 2; // Added together for a bold decimal

    private Spreadsheet() {
    }

    static byte[] of(List<Sheet> sheets) {
        StringBuilder types = new StringBuilder(), list = new StringBuilder(), links = new StringBuilder();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 1; i <= sheets.size(); i++) {
                types.append("<Override PartName=\"/xl/worksheets/sheet").append(i).append(".xml\" ContentType=\"")
                        .append(TYPE).append("worksheet+xml\"/>");
                list.append("<sheet name=\"").append(escape(sheets.get(i - 1).name())).append("\" sheetId=\"").append(i)
                        .append("\" r:id=\"rId").append(i).append("\"/>");
                links.append(link(i, "worksheet", "worksheets/sheet" + i + ".xml"));
                put(zip, "xl/worksheets/sheet" + i + ".xml", sheet(sheets.get(i - 1)));
            }
            put(zip, "[Content_Types].xml", "<Types xmlns=\"" + PACKAGE + "content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + TYPE + "sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + TYPE + "styles+xml\"/>" + types + "</Types>");
            put(zip, "_rels/.rels", links(link(1, "officeDocument", "xl/workbook.xml")));
            put(zip, "xl/workbook.xml", "<workbook xmlns=\"" + MAIN + "\" xmlns:r=\"" + REL + "\"><sheets>" + list
                    + "</sheets></workbook>");
            put(zip, "xl/_rels/workbook.xml.rels", links(links + link(sheets.size() + 1, "styles", "styles.xml")));
            put(zip, "xl/styles.xml", "<styleSheet xmlns=\"" + MAIN + "\"><fonts count=\"2\">"
                    + "<font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                    + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                    + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                    + "<cellXfs count=\"4\">" + style(0, 0) + style(0, 1) + style(4, 0) + style(4, 1) + "</cellXfs></styleSheet>");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static String sheet(Sheet s) {
        int columns = s.rows().stream().mapToInt(List::size).max().orElse(1);
        StringBuilder x = new StringBuilder("<worksheet xmlns=\"" + MAIN + "\">");
        if (s.table()) {
            x.append("<sheetViews><sheetView workbookViewId=\"0\"><pane xSplit=\"1\" ySplit=\"1\" topLeftCell=\"B2\" "
                    + "activePane=\"bottomRight\" state=\"frozen\"/></sheetView></sheetViews>");
        }
        x.append("<cols><col min=\"1\" max=\"1\" width=\"28\" customWidth=\"1\"/><col min=\"2\" max=\"")
                .append(Math.max(2, columns)).append("\" width=\"16\" customWidth=\"1\"/></cols><sheetData>");
        for (int r = 0; r < s.rows().size(); r++) {
            int weight = r == 0 || s.table() && r == s.rows().size() - 1 ? BOLD : 0;
            x.append("<row r=\"").append(r + 1).append("\">");
            for (int c = 0; c < s.rows().get(r).size(); c++) {
                Object value = s.rows().get(r).get(c);
                if (value == null) {
                    continue;
                }
                String at = "<c r=\"" + column(c) + (r + 1) + "\" s=\"" + (weight + (value instanceof Double ? DECIMAL : 0));
                x.append(at).append(value instanceof Number ? "\"><v>" + value + "</v></c>"
                        : "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" + escape(value.toString()) + "</t></is></c>");
            }
            x.append("</row>");
        }
        return x.append("</sheetData></worksheet>").toString();
    }

    private static String column(int index) {
        return (index < 26 ? "" : column(index / 26 - 1)) + (char) ('A' + index % 26);
    }

    private static String style(int format, int font) {
        return "<xf numFmtId=\"" + format + "\" fontId=\"" + font + "\" fillId=\"0\" borderId=\"0\" xfId=\"0\""
                + (format > 0 ? " applyNumberFormat=\"1\"" : "") + (font > 0 ? " applyFont=\"1\"" : "") + "/>";
    }

    private static String link(int id, String kind, String target) {
        return "<Relationship Id=\"rId" + id + "\" Type=\"" + REL + "/" + kind + "\" Target=\"" + target + "\"/>";
    }

    private static String links(String all) {
        return "<Relationships xmlns=\"" + PACKAGE + "relationships\">" + all + "</Relationships>";
    }

    /** Also drops the control characters that XML does not allow. */
    private static String escape(String text) {
        return text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", "").replace("&", "&amp;")
                .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write((XML + content).getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
