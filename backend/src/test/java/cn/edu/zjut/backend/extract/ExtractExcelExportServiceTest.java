package cn.edu.zjut.backend.extract;

import cn.edu.zjut.backend.extract.dto.ExtractEvidenceResponse;
import cn.edu.zjut.backend.extract.dto.ExtractResultResponse;
import cn.edu.zjut.backend.extract.service.ExtractExcelExportService;
import cn.edu.zjut.backend.extract.service.ExtractResultService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExtractExcelExportServiceTest {

    @Mock
    private ExtractResultService extractResultService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ExtractExcelExportService exportService;

    @BeforeEach
    void setUp() {
        exportService = new ExtractExcelExportService(extractResultService);
    }

    @Test
    void shouldGenerateResultAndEvidenceSheets() throws Exception {
        ExtractEvidenceResponse evidence = new ExtractEvidenceResponse(
                17L, 10L, 20L, "合同.pdf", 3, "PARAGRAPH",
                "合同编号：PO-2026-001",
                objectMapper.readTree("{\"type\":\"PDF\",\"pageNo\":2}"));
        ExtractResultResponse result = new ExtractResultResponse(
                100L, "/contract_no", "", objectMapper.readTree("\"PO-2026-001\""),
                "FOUND", BigDecimal.valueOf(0.98), 0, 10L, List.of(evidence));
        when(extractResultService.getResults(1L)).thenReturn(List.of(result));

        byte[] bytes = exportService.export(1L);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(workbook.getSheet("抽取结果")).isNotNull();
            assertThat(workbook.getSheet("证据")).isNotNull();

            Sheet resultSheet = workbook.getSheet("抽取结果");
            assertThat(resultSheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("/contract_no");
            assertThat(resultSheet.getRow(1).getCell(3).getStringCellValue()).isEqualTo("PO-2026-001");
            assertThat(resultSheet.getRow(1).getCell(4).getStringCellValue()).isEqualTo("FOUND");
            assertThat(resultSheet.getRow(1).getCell(5).getNumericCellValue()).isEqualTo(0.98);
            assertThat(resultSheet.getRow(1).getCell(8).getStringCellValue()).isEqualTo("17");

            Sheet evidenceSheet = workbook.getSheet("证据");
            assertThat(evidenceSheet.getRow(1).getCell(3).getNumericCellValue()).isEqualTo(17);
            assertThat(evidenceSheet.getRow(1).getCell(9).getStringCellValue())
                    .isEqualTo("合同编号：PO-2026-001");
            assertThat(evidenceSheet.getRow(1).getCell(10).getStringCellValue())
                    .contains("pageNo");
        }
    }

    @Test
    void shouldEscapeFormulaLikeValues() throws Exception {
        ExtractResultResponse result = new ExtractResultResponse(
                101L, "/amount", "", objectMapper.readTree("\"=1+1\""),
                "FOUND", BigDecimal.valueOf(0.8), 0, 10L, List.of());
        when(extractResultService.getResults(1L)).thenReturn(List.of(result));

        byte[] bytes = exportService.export(1L);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheet("抽取结果");
            assertThat(sheet.getRow(1).getCell(3).getStringCellValue()).isEqualTo("'=1+1");
        }
    }
}
