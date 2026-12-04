package cn.edu.zjut.backend.parsing;

import cn.edu.zjut.backend.parsing.dto.ParsedBlock;
import cn.edu.zjut.backend.parsing.service.DocumentContentParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentContentParserTest {

    private final DocumentContentParser parser = new DocumentContentParser(new ObjectMapper());

    @Test
    void shouldParsePlainTextIntoParagraphBlocks() {
        byte[] content = "第一段内容。\n\n第二段内容。".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        List<ParsedBlock> blocks = parser.parse(new ByteArrayInputStream(content), "说明.txt");

        assertThat(blocks).extracting(ParsedBlock::blockType)
                .containsOnly("PARAGRAPH");
        assertThat(blocks).extracting(ParsedBlock::content)
                .containsExactly("第一段内容。", "第二段内容。");
    }

    @Test
    void shouldPreserveSpreadsheetRowsAsTableJson() throws Exception {
        byte[] content;
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("供应商");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("名称");
            header.createCell(1).setCellValue("金额");
            var data = sheet.createRow(1);
            data.createCell(0).setCellValue("甲公司");
            data.createCell(1).setCellValue(125.5);
            workbook.write(output);
            content = output.toByteArray();
        }

        List<ParsedBlock> blocks = parser.parse(new ByteArrayInputStream(content), "供应商.xlsx");

        assertThat(blocks).hasSize(1);
        assertThat(blocks.getFirst().blockType()).isEqualTo("TABLE");
        assertThat(blocks.getFirst().content()).contains("名称 | 金额", "甲公司 | 125.5");
        assertThat(blocks.getFirst().tableJson()).contains("供应商", "甲公司");
        assertThat(blocks.getFirst().sourceLocation())
                .contains("\"type\":\"EXCEL\"", "\"sheetName\":\"供应商\"",
                        "\"rowStart\":0", "\"rowEnd\":1");
    }

    @Test
    void shouldAttachParagraphRangeToWordBlocks() throws Exception {
        byte[] content;
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.createParagraph().createRun().setText("第一段");
            document.createParagraph().createRun().setText("第二段");
            document.write(output);
            content = output.toByteArray();
        }

        List<ParsedBlock> blocks = parser.parse(new ByteArrayInputStream(content), "说明.docx");

        assertThat(blocks).hasSize(2);
        assertThat(blocks.get(0).sourceLocation())
                .contains("\"type\":\"DOCX\"", "\"paragraphStart\":0", "\"paragraphEnd\":0");
        assertThat(blocks.get(1).sourceLocation())
                .contains("\"type\":\"DOCX\"", "\"paragraphStart\":1", "\"paragraphEnd\":1");
    }

    @Test
    void shouldAttachPageNumberToPdfBlocks() throws Exception {
        byte[] content;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText("Evidence on page one");
                stream.endText();
            }
            document.save(output);
            content = output.toByteArray();
        }

        List<ParsedBlock> blocks = parser.parse(new ByteArrayInputStream(content), "证据.pdf");

        assertThat(blocks).isNotEmpty();
        assertThat(blocks).allSatisfy(block -> assertThat(block.sourceLocation())
                .contains("\"type\":\"PDF\"", "\"pageNo\":1"));
    }

    @Test
    void shouldSplitLongTextWithinConfiguredBlockLimit() {
        byte[] content = ("长文本内容 ").repeat(500).getBytes(java.nio.charset.StandardCharsets.UTF_8);

        List<ParsedBlock> blocks = parser.parse(new ByteArrayInputStream(content), "长文.txt");

        assertThat(blocks).hasSizeGreaterThan(1);
        assertThat(blocks).allSatisfy(block -> assertThat(block.content().length()).isLessThanOrEqualTo(1200));
    }
}
