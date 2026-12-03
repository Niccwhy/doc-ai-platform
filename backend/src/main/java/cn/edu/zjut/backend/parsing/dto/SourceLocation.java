package cn.edu.zjut.backend.parsing.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 解析块在源文件中的位置元数据，用于证据点击定位。
 * 不同文件类型仅填充对应字段，其余字段保持为空。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SourceLocation(
        String type,
        Integer pageNo,
        Integer paragraphStart,
        Integer paragraphEnd,
        Integer tableIndex,
        String sheetName,
        Integer rowStart,
        Integer rowEnd,
        Integer columnStart,
        Integer columnEnd) {

    public static SourceLocation pdfPage(int pageNo) {
        return new SourceLocation("PDF", pageNo, null, null, null, null, null, null, null, null);
    }

    public static SourceLocation docxParagraph(int paragraphIndex) {
        return new SourceLocation("DOCX", null, paragraphIndex, paragraphIndex, null, null, null, null, null, null);
    }

    public static SourceLocation docxTable(int tableIndex, int rowStart, int rowEnd) {
        return new SourceLocation("DOCX", null, null, null, tableIndex, null, rowStart, rowEnd, null, null);
    }

    public static SourceLocation excelRows(String sheetName, int rowStart, int rowEnd,
                                           int columnStart, int columnEnd) {
        return new SourceLocation("EXCEL", null, null, null, null, sheetName,
                rowStart, rowEnd, columnStart, columnEnd);
    }

    public static SourceLocation textParagraph(int paragraphIndex) {
        return new SourceLocation("TEXT", null, paragraphIndex, paragraphIndex, null, null, null, null, null, null);
    }
}
