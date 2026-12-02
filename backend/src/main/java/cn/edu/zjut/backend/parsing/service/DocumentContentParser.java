package cn.edu.zjut.backend.parsing.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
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
        int index = 0;
        String title = metadata.get(TikaCoreProperties.TITLE);
        if (title != null && !title.isBlank()) {
            blocks.add(new ParsedBlock("TITLE", title.strip(), null));
            index++;
        }
        for (String paragraph : paragraphs(handler.toString())) {
            for (String chunk : splitLongText(paragraph)) {
                blocks.add(new ParsedBlock("PARAGRAPH", chunk, null));
            }
        }
        return requireBlocks(blocks, fileName);
    }

    private List<ParsedBlock> parseSpreadsheet(InputStream inputStream) throws IOException {
        List<ParsedBlock> blocks = new ArrayList<>();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            for (Sheet sheet : workbook) {
                List<List<String>> rows = new ArrayList<>();
                for (Row row : sheet) {
                    List<String> cells = readCells(row, formatter);
                    if (cells.stream().anyMatch(value -> !value.isBlank())) {
                        rows.add(cells);
                    }
                }
                addTableBlocks(blocks, sheet.getSheetName(), rows);
            }
        }
        return requireBlocks(blocks, "Excel 文档");
    }

    private List<ParsedBlock> parseWordDocument(InputStream inputStream) throws IOException {
        List<ParsedBlock> blocks = new ArrayList<>();
        try (XWPFDocument document = new XWPFDocument(inputStream)) {
            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String text = paragraph.getText().strip();
                    if (text.isEmpty()) {
                        continue;
                    }
                    String style = paragraph.getStyle();
                    boolean title = style != null
                            && (style.equalsIgnoreCase("Title") || style.toLowerCase(Locale.ROOT).startsWith("heading"));
                    for (String chunk : splitLongText(text)) {
                        blocks.add(new ParsedBlock(title ? "TITLE" : "PARAGRAPH", chunk, null));
                    }
                } else if (element instanceof XWPFTable table) {
                    List<List<String>> rows = new ArrayList<>();
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = row.getTableCells().stream()
                                .map(cell -> cell.getText().strip())
                                .toList();
                        rows.add(cells);
                    }
                    addTableBlocks(blocks, "table", rows);
                }
            }
        }
        return requireBlocks(blocks, "Word 文档");
    }

    private void addTableBlocks(List<ParsedBlock> blocks, String tableName, List<List<String>> rows) {
        for (int start = 0; start < rows.size(); start += TABLE_ROWS_PER_BLOCK) {
            List<List<String>> rowChunk = rows.subList(start, Math.min(start + TABLE_ROWS_PER_BLOCK, rows.size()));
            String content = tableName + "\n" + rowChunk.stream()
                    .map(row -> String.join(" | ", row))
                    .reduce((left, right) -> left + "\n" + right)
                    .orElse("");
            Map<String, Object> table = new LinkedHashMap<>();
            table.put("name", tableName);
            table.put("startRow", start);
            table.put("rows", rowChunk);
            try {
                blocks.add(new ParsedBlock("TABLE", content, objectMapper.writeValueAsString(table)));
            } catch (JsonProcessingException exception) {
                throw new BizException(500, "表格结构序列化失败", exception);
            }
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
}
