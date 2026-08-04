package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsExportMapper.ExportTable;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Renders the flat {@link ExportTable} representation produced by
 * {@link AnalyticsExportMapper} into CSV, XLSX, or PDF bytes.
 *
 * Kept report-agnostic on purpose: every analytics report (overview,
 * revenue, users, api-usage, logins, tickets, dashboard) already reduces to
 * a List<ExportTable>, so this service only needs one writer per format
 * rather than one per report.
 */
@Service
public class AnalyticsExportService {

    public enum Format { CSV, XLSX, PDF }

    public byte[] export(String reportTitle, List<ExportTable> tables, Format format) {
        return switch (format) {
            case CSV -> toCsv(tables);
            case XLSX -> toXlsx(tables);
            case PDF -> toPdf(reportTitle, tables);
        };
    }

    public String fileName(String reportKey, Format format, LocalDate generatedOn) {
        String stamp = generatedOn.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        String ext = switch (format) {
            case CSV -> "csv";
            case XLSX -> "xlsx";
            case PDF -> "pdf";
        };
        return "analytics-" + reportKey + "-" + stamp + "." + ext;
    }

    public String contentType(Format format) {
        return switch (format) {
            case CSV -> "text/csv";
            case XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case PDF -> "application/pdf";
        };
    }

    // ---- CSV ---------------------------------------------------------------

    private byte[] toCsv(List<ExportTable> tables) {
        StringBuilder sb = new StringBuilder();
        for (ExportTable table : tables) {
            sb.append(csvEscape(table.title())).append('\n');
            sb.append(String.join(",", table.headers().stream().map(this::csvEscape).toList())).append('\n');
            for (List<String> row : table.rows()) {
                sb.append(String.join(",", row.stream().map(this::csvEscape).toList())).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String csvEscape(String value) {
        if (value == null) return "";
        boolean needsQuoting = value.contains(",") || value.contains("\"") || value.contains("\n");
        String escaped = value.replace("\"", "\"\"");
        return needsQuoting ? "\"" + escaped + "\"" : escaped;
    }

    // ---- XLSX ----------------------------------------------------------------

    private byte[] toXlsx(List<ExportTable> tables) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = workbook.createCellStyle();
            Font boldFont = workbook.createFont();
            boldFont.setBold(true);
            headerStyle.setFont(boldFont);

            for (ExportTable table : tables) {
                Sheet sheet = workbook.createSheet(safeSheetName(workbook, table.title()));
                int rowIdx = 0;

                Row headerRow = sheet.createRow(rowIdx++);
                for (int c = 0; c < table.headers().size(); c++) {
                    Cell cell = headerRow.createCell(c);
                    cell.setCellValue(table.headers().get(c));
                    cell.setCellStyle(headerStyle);
                }

                for (List<String> dataRow : table.rows()) {
                    Row row = sheet.createRow(rowIdx++);
                    for (int c = 0; c < dataRow.size(); c++) {
                        row.createCell(c).setCellValue(dataRow.get(c));
                    }
                }

                for (int c = 0; c < table.headers().size(); c++) {
                    sheet.autoSizeColumn(c);
                }
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to generate XLSX export", e);
        }
    }

    private String safeSheetName(Workbook workbook, String title) {
        String base = WorkbookUtilLike.sanitize(title);
        String candidate = base;
        int suffix = 1;
        while (workbook.getSheet(candidate) != null) {
            candidate = base.substring(0, Math.min(base.length(), 27)) + "-" + (++suffix);
        }
        return candidate;
    }

    /** Minimal inline replacement for POI's WorkbookUtil.createSafeSheetName to avoid an extra import surface. */
    private static final class WorkbookUtilLike {
        static String sanitize(String name) {
            String cleaned = name.replaceAll("[\\[\\]:*?/\\\\]", " ").trim();
            if (cleaned.isEmpty()) cleaned = "Sheet";
            return cleaned.length() > 31 ? cleaned.substring(0, 31) : cleaned;
        }
    }

    // ---- PDF -------------------------------------------------------------

    private static final float PAGE_MARGIN = 40f;
    private static final float ROW_HEIGHT = 16f;
    private static final float FONT_SIZE = 9f;
    private static final float TITLE_FONT_SIZE = 16f;
    private static final float TABLE_TITLE_FONT_SIZE = 12f;

    private byte[] toPdf(String reportTitle, List<ExportTable> tables) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfCursor cursor = new PdfCursor(document);
            cursor.writeTitle(reportTitle);

            for (ExportTable table : tables) {
                cursor.writeTableTitle(table.title());
                cursor.writeTable(table.headers(), table.rows());
            }

            cursor.close();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to generate PDF export", e);
        }
    }

    /** Handles page creation/pagination while streaming table rows into a PDF. */
    private static final class PdfCursor {
        private final PDDocument document;
        private PDPage page;
        private PDPageContentStream stream;
        private float y;

        PdfCursor(PDDocument document) throws IOException {
            this.document = document;
            newPage();
        }

        private void newPage() throws IOException {
            if (stream != null) stream.close();
            page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = PDRectangle.A4.getHeight() - PAGE_MARGIN;
        }

        private void ensureSpace(float needed) throws IOException {
            if (y - needed < PAGE_MARGIN) {
                newPage();
            }
        }

        void writeTitle(String text) throws IOException {
            ensureSpace(TITLE_FONT_SIZE + 10);
            stream.beginText();
            stream.setFont(PDType1Font.HELVETICA_BOLD, TITLE_FONT_SIZE);
            stream.newLineAtOffset(PAGE_MARGIN, y);
            stream.showText(winAnsiSafe(text));
            stream.endText();
            y -= TITLE_FONT_SIZE + 14;
        }

        void writeTableTitle(String text) throws IOException {
            ensureSpace(TABLE_TITLE_FONT_SIZE + 10);
            stream.beginText();
            stream.setFont(PDType1Font.HELVETICA_BOLD, TABLE_TITLE_FONT_SIZE);
            stream.newLineAtOffset(PAGE_MARGIN, y);
            stream.showText(winAnsiSafe(text));
            stream.endText();
            y -= TABLE_TITLE_FONT_SIZE + 8;
        }

        private String winAnsiSafe(String text) {
            return text == null ? "" : text.replaceAll("[^\\x00-\\xFF]", "?");
        }

        void writeTable(List<String> headers, List<List<String>> rows) throws IOException {
            float usableWidth = PDRectangle.A4.getWidth() - 2 * PAGE_MARGIN;
            float colWidth = usableWidth / Math.max(1, headers.size());

            writeRow(headers, colWidth, true);
            for (List<String> row : rows) {
                writeRow(row, colWidth, false);
            }
            y -= 10;
        }

        private void writeRow(List<String> cells, float colWidth, boolean bold) throws IOException {
            ensureSpace(ROW_HEIGHT);
            stream.beginText();
            stream.setFont(bold
                ? PDType1Font.HELVETICA_BOLD
                : PDType1Font.HELVETICA, FONT_SIZE);
            stream.newLineAtOffset(PAGE_MARGIN, y);
            float x = PAGE_MARGIN;
            for (String cell : cells) {
                stream.newLineAtOffset(x == PAGE_MARGIN ? 0 : colWidth, 0);
                stream.showText(truncate(cell == null ? "" : cell, colWidth));
                x += colWidth;
            }
            stream.endText();
            y -= ROW_HEIGHT;
        }

        private String truncate(String text, float colWidth) {
            // Standard PDF fonts use WinAnsi encoding, so keep this ASCII-only
            // (e.g. no U+2026 ellipsis) to avoid an encoding exception at draw time.
            int maxChars = Math.max(4, (int) (colWidth / (FONT_SIZE * 0.55f)));
            String ascii = winAnsiSafe(text);
            return ascii.length() > maxChars ? ascii.substring(0, maxChars - 3) + "..." : ascii;
        }

        void close() throws IOException {
            if (stream != null) stream.close();
        }
    }
}
