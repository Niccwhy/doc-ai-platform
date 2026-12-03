package cn.edu.zjut.backend.parsing.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import cn.edu.zjut.backend.parsing.dto.SourceLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DocumentContentParser {

    private static final int MAX_BLOCK_CHARACTERS = 1200;
    private static final int MAX_PARSED_CHARACTERS = 5_000_000;
    private static final int TABLE_ROWS_PER_BLOCK = 25;

    private final ObjectMapper objectMapper;

    public List<ParsedBlock> parse(InputStream inputStream, String fileName) {
        String extension = extension(fileName);
        try {
            return switch (extension) {
                case "xls", "xlsx" -> parseSpreadsheet(inputStream);
                case "docx" -> parseWordDocument(inputStream);
                case "pdf" -> parsePdfDocument(inputStream);
                default -> parseWithTika(inputStream, fileName);
            };
        } catch (IOException | TikaException | org.xml.sax.SAXException | RuntimeException exception) {
            if (exception instanceof BizException bizException) {
                throw bizException;
            }
            throw new BizException(422, "文档解析失败: " + fileName, exception);
        }
    }

    private List<ParsedBlock> parseWithTika(InputStream inputStream, String fileName)
            throws IOException, TikaException, org.xml.sax.SAXException {
        Metadata metadata = new Metadata();
        metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName);
        BodyContentHandler handler = new BodyContentHandler(MAX_PARSED_CHARACTERS);
        new AutoDetectParser().parse(inputStream, handler, metadata, new ParseContext());

        List<ParsedBlock> blocks = new ArrayList<>();
        String title = metadata.get(TikaCoreProperties.TITLE);
        if (title != null && !title.isBlank()) {
            blocks.add(new ParsedBlock("TITLE", title.strip(), null, null));
        }
        int paragraphIndex = 0;
        for (String paragraph : paragraphs(handler.toString())) {
            String sourceLocation = toJson(SourceLocation.textParagraph(paragraphIndex++));
            for (String chunk : splitLongText(paragraph)) {
                blocks.add(new ParsedBlock("PARAGRAPH", chunk, null, sourceLocation));
            }
        }
        return requireBlocks(blocks, fileName);
    }

    /**
     * 逐页提取 PDF 文本，并在每个解析块上记录页码，供证据点击定位。
     */
    private List<ParsedBlock> parsePdfDocument(InputStream inputStream) throws IOException {
        List<ParsedBlock> blocks = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(inputStream.readAllBytes())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            for (int pageNo = 1; pageNo <= document.getNumberOfPages(); pageNo++) {
                stripper.setStartPage(pageNo);
                stripper.setEndPage(pageNo);
                String sourceLocation = toJson(SourceLocation.pdfPage(pageNo));
                for (String paragraph : paragraphs(stripper.getText(document))) {
                    for (String chunk : splitLongText(paragraph)) {
                        blocks.add(new ParsedBlock("PARAGRAPH", chunk, null, sourceLocation));
                    }
                }
            }
        }
        return requireBlocks(blocks, "PDF 文档");
    }

    private List<ParsedBlock> parseSpreadsheet(InputStream inputStream) throws IOException {
        List<ParsedBlock> blocks = new ArrayList<>();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            for (Sheet sheet : workbook) {
                List<TableRow> rows = new ArrayList<>();
                for (Row row : sheet) {
                    List<String> cells = readCells(row, formatter);
                    if (cells.stream().anyMatch(value -> !value.isBlank())) {
                        rows.add(new TableRow(row.getRowNum(), cells));
                    }
                }
                addTableBlocks(blocks, sheet.getSheetName(), rows,
                        (startRow, endRow, columnStart, columnEnd) -> SourceLocation.excelRows(
                                sheet.getSheetName(), startRow, endRow, columnStart, columnEnd));
            }
        }
        return requireBlocks(blocks, "Excel 文档");
    }

    private List<ParsedBlock> parseWordDocument(InputStream inputStream) throws IOException {
        List<ParsedBlock> blocks = new ArrayList<>();
        try (XWPFDocument document = new XWPFDocument(inputStream)) {
            int paragraphIndex = 0;
            int tableIndex = 0;
            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    int currentParagraphIndex = paragraphIndex++;
                    String text = paragraph.getText().strip();
                    if (text.isEmpty()) {
                        continue;
                    }
                    String style = paragraph.getStyle();
                    boolean title = style != null
                            && (style.equalsIgnoreCase("Title") || style.toLowerCase(Locale.ROOT).startsWith("heading"));
                    String sourceLocation = toJson(SourceLocation.docxParagraph(currentParagraphIndex));
                    for (String chunk : splitLongText(text)) {
                        blocks.add(new ParsedBlock(title ? "TITLE" : "PARAGRAPH", chunk, null, sourceLocation));
                    }
                } else if (element instanceof XWPFTable table) {
                    int currentTableIndex = tableIndex++;
                    List<TableRow> rows = new ArrayList<>();
                    int rowIndex = 0;
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = row.getTableCells().stream()
                                .map(cell -> cell.getText().strip())
                                .toList();
                        rows.add(new TableRow(rowIndex++, cells));
                    }
                    addTableBlocks(blocks, "table", rows,
                            (startRow, endRow, columnStart, columnEnd) -> SourceLocation.docxTable(
                                    currentTableIndex, startRow, endRow));
                }
            }
        }
        return requireBlocks(blocks, "Word 文档");
    }

    private void addTableBlocks(List<ParsedBlock> blocks, String tableName, List<TableRow> rows,
                                TableLocationFactory locationFactory) {
        for (int start = 0; start < rows.size(); start += TABLE_ROWS_PER_BLOCK) {
            int end = Math.min(start + TABLE_ROWS_PER_BLOCK, rows.size());
            List<TableRow> rowChunk = rows.subList(start, end);
            String content = tableName + "\n" + rowChunk.stream()
                    .map(row -> String.join(" | ", row.cells()))
                    .reduce((left, right) -> left + "\n" + right)
                    .orElse("");
            int columnEnd = rowChunk.stream().mapToInt(row -> row.cells().size()).max().orElse(1) - 1;
            if (columnEnd < 0) {
                columnEnd = 0;
            }
            Map<String, Object> table = new LinkedHashMap<>();
            table.put("name", tableName);
            table.put("startRow", rowChunk.getFirst().rowNumber());
            table.put("rows", rowChunk.stream().map(TableRow::cells).toList());
            SourceLocation sourceLocation = locationFactory.create(
                    rowChunk.getFirst().rowNumber(), rowChunk.getLast().rowNumber(), 0, columnEnd);
            blocks.add(new ParsedBlock("TABLE", content, toJson(table), toJson(sourceLocation)));
        }
    }

    private static List<String> readCells(Row row, DataFormatter formatter) {
        List<String> cells = new ArrayList<>();
        short lastCell = row.getLastCellNum();
        for (int column = 0; column < Math.max(lastCell, 0); column++) {
            Cell cell = row.getCell(column, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            cells.add(cell == null ? "" : formatter.formatCellValue(cell).strip());
        }
        while (!cells.isEmpty() && cells.get(cells.size() - 1).isEmpty()) {
            cells.remove(cells.size() - 1);
        }
        return cells;
    }

    private static List<String> paragraphs(String text) {
        String normalized = text.replace('\u00a0', ' ').replace("\r\n", "\n").strip();
        if (normalized.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String paragraph : normalized.split("\\n\\s*\\n+")) {
            String trimmed = paragraph.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!trimmed.contains("\n")) {
                result.add(trimmed);
            } else {
                for (String line : trimmed.split("\\n+")) {
                    if (!line.isBlank()) {
                        result.add(line.strip());
                    }
                }
            }
        }
        return result;
    }

    private static List<String> splitLongText(String text) {
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + MAX_BLOCK_CHARACTERS, text.length());
            if (end < text.length()) {
                int boundary = text.lastIndexOf(' ', end);
                if (boundary > start + MAX_BLOCK_CHARACTERS / 2) {
                    end = boundary;
                }
            }
            chunks.add(text.substring(start, end).strip());
            start = end;
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
        }
        return chunks;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "解析元数据序列化失败", exception);
        }
    }

    private static List<ParsedBlock> requireBlocks(List<ParsedBlock> blocks, String fileName) {
        if (blocks.isEmpty()) {
            throw new BizException(422, "文档中未提取到可用文本或表格: " + fileName);
        }
        return blocks;
    }

    private static String extension(String fileName) {
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private record TableRow(int rowNumber, List<String> cells) {
    }

    @FunctionalInterface
    private interface TableLocationFactory {
        SourceLocation create(int startRow, int endRow, int columnStart, int columnEnd);
    }
}
