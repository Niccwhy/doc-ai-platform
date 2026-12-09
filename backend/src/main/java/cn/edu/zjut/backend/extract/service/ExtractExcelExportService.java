package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.ExtractEvidenceResponse;
import cn.edu.zjut.backend.extract.dto.ExtractResultResponse;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

/**
 * 按请求生成抽取结果 Excel，不写入 MinIO 或文档资产库。
 */
@Service
@RequiredArgsConstructor
public class ExtractExcelExportService {

    private static final String[] RESULT_HEADERS = {
            "结果ID", "字段路径", "实例路径", "字段值", "状态", "置信度", "人工修改", "文档ID", "证据块ID"
    };
    private static final String[] EVIDENCE_HEADERS = {
            "结果ID", "字段路径", "实例路径", "块ID", "文档ID", "版本ID",
            "文件名", "块序号", "块类型", "内容", "源位置"
    };

    private final ExtractResultService extractResultService;

    public byte[] export(Long taskId) {
        List<ExtractResultResponse> results = extractResultService.getResults(taskId);
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle wrapStyle = createWrapStyle(workbook);
            writeResultSheet(workbook, results, headerStyle, wrapStyle);
            writeEvidenceSheet(workbook, results, headerStyle, wrapStyle);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new BizException(500, "抽取结果 Excel 生成失败", exception);
        }
    }

    private void writeResultSheet(XSSFWorkbook workbook, List<ExtractResultResponse> results,
                                  CellStyle headerStyle, CellStyle wrapStyle) {
        Sheet sheet = workbook.createSheet("抽取结果");
        Row header = sheet.createRow(0);
        for (int index = 0; index < RESULT_HEADERS.length; index++) {
            Cell cell = header.createCell(index);
            cell.setCellValue(RESULT_HEADERS[index]);
            cell.setCellStyle(headerStyle);
        }
        sheet.createFreezePane(0, 1);
        sheet.setAutoFilter(new CellRangeAddress(0, 0, 0, RESULT_HEADERS.length - 1));

        int rowIndex = 1;
        for (ExtractResultResponse result : results) {
            Row row = sheet.createRow(rowIndex++);
            row.createCell(0).setCellValue(result.resultId() == null ? 0 : result.resultId());
            setText(row, 1, result.schemaPath(), wrapStyle);
            setText(row, 2, result.instancePath(), wrapStyle);
            setText(row, 3, formatValue(result.value()), wrapStyle);
            setText(row, 4, result.status(), wrapStyle);
            setConfidence(row, 5, result.confidence());
            setText(row, 6, Integer.valueOf(1).equals(result.isModified()) ? "是" : "否", wrapStyle);
            if (result.documentId() == null) {
                row.createCell(7).setBlank();
            } else {
                row.createCell(7).setCellValue(result.documentId());
            }
            setText(row, 8, joinEvidenceIds(result.evidence()), wrapStyle);
        }
        setWidths(sheet, new int[]{10, 30, 20, 40, 12, 10, 10, 10, 20});
    }

    private void writeEvidenceSheet(XSSFWorkbook workbook, List<ExtractResultResponse> results,
                                    CellStyle headerStyle, CellStyle wrapStyle) {
        Sheet sheet = workbook.createSheet("证据");
        Row header = sheet.createRow(0);
        for (int index = 0; index < EVIDENCE_HEADERS.length; index++) {
            Cell cell = header.createCell(index);
            cell.setCellValue(EVIDENCE_HEADERS[index]);
            cell.setCellStyle(headerStyle);
        }
        sheet.createFreezePane(0, 1);
        sheet.setAutoFilter(new CellRangeAddress(0, 0, 0, EVIDENCE_HEADERS.length - 1));

        int rowIndex = 1;
        for (ExtractResultResponse result : results) {
            for (ExtractEvidenceResponse evidence : result.evidence()) {
                Row row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(result.resultId() == null ? 0 : result.resultId());
                setText(row, 1, result.schemaPath(), wrapStyle);
                setText(row, 2, result.instancePath(), wrapStyle);
                if (evidence.blockId() == null) {
                    row.createCell(3).setBlank();
                } else {
                    row.createCell(3).setCellValue(evidence.blockId());
                }
                if (evidence.documentId() == null) {
                    row.createCell(4).setBlank();
                } else {
                    row.createCell(4).setCellValue(evidence.documentId());
                }
                if (evidence.documentVersionId() == null) {
                    row.createCell(5).setBlank();
                } else {
                    row.createCell(5).setCellValue(evidence.documentVersionId());
                }
                setText(row, 6, evidence.fileName(), wrapStyle);
                if (evidence.blockIndex() == null) {
                    row.createCell(7).setBlank();
                } else {
                    row.createCell(7).setCellValue(evidence.blockIndex());
                }
                setText(row, 8, evidence.blockType(), wrapStyle);
                setText(row, 9, evidence.content(), wrapStyle);
                setText(row, 10, evidence.sourceLocation() == null
                        ? null : evidence.sourceLocation().toString(), wrapStyle);
            }
        }
        setWidths(sheet, new int[]{10, 30, 20, 10, 10, 10, 24, 10, 12, 60, 40});
    }

    private static CellStyle createHeaderStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    private static CellStyle createWrapStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setWrapText(true);
        style.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.TOP);
        return style;
    }

    private static void setText(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        if (value == null) {
            cell.setBlank();
        } else {
            cell.setCellValue(safeText(value));
        }
        cell.setCellStyle(style);
    }

    private static void setConfidence(Row row, int column, BigDecimal confidence) {
        Cell cell = row.createCell(column);
        if (confidence == null) {
            cell.setBlank();
        } else {
            cell.setCellValue(confidence.doubleValue());
        }
    }

    private static String formatValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        if (value.isTextual() || value.isNumber() || value.isBoolean()) {
            return value.asText();
        }
        return value.toString();
    }

    private static String joinEvidenceIds(List<ExtractEvidenceResponse> evidence) {
        return evidence.stream()
                .map(ExtractEvidenceResponse::blockId)
                .filter(java.util.Objects::nonNull)
                .map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
    }

    /**
     * 防止字段值以 = + - @ 开头时被 Excel 当作公式执行。
     */
    private static String safeText(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@') {
            return "'" + value;
        }
        return value;
    }

    private static void setWidths(Sheet sheet, int[] widths) {
        for (int index = 0; index < widths.length; index++) {
            sheet.setColumnWidth(index, widths[index] * 256);
        }
    }
}
