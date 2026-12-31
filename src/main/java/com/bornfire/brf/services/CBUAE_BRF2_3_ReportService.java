package com.bornfire.brf.services;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.transaction.Transactional;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.ModelAndView;

import com.bornfire.brf.entities.CBUAE_BRF2_3_Archival_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Archival_Detail_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Archival_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Archival_Summary_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Detail_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_3_Summary_Repo;

@Component
@Service
public class CBUAE_BRF2_3_ReportService {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF2_3_ReportService.class);

	@Autowired
	private Environment env;

	@Autowired
	SessionFactory sessionFactory;

	@Autowired
	CBUAE_BRF2_3_Detail_Repo CBUAE_BRF2_3_DETAIL_REPO;

	@Autowired
	CBUAE_BRF2_3_Summary_Repo CBUAE_BRF2_3_SUMMARY_REPO;

	@Autowired
	CBUAE_BRF2_3_Archival_Detail_Repo BRF2_3_archival_detail_repo;

	@Autowired
	CBUAE_BRF2_3_Archival_Summary_Repo BRF2_3_Archival_Summary_Repo;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	SimpleDateFormat dateformat = new SimpleDateFormat("dd-MMM-yyyy");

	// Accepts 30/06/2025, 30-06-2025 and 30-Jun-2025
	private Date parseReportDate(String value) throws ParseException {
		String pattern = "dd-MMM-yyyy";
		if (value.contains("/")) {
			pattern = "dd/MM/yyyy";
		} else if (value.matches("\\d{2}-\\d{2}-\\d{4}")) {
			pattern = "dd-MM-yyyy";
		}
		return new SimpleDateFormat(pattern, java.util.Locale.ENGLISH).parse(value);
	}

	private void writeCell(Row row, int colIdx, BigDecimal value, CellStyle numberStyle, CellStyle textStyle) {
		Cell cell = row.createCell(colIdx);
		if (value != null) {
			cell.setCellValue(value.doubleValue());
			cell.setCellStyle(numberStyle);
		} else {
			// Leave blank so Excel SUM/+ formulas do not evaluate to #VALUE!
			cell.setCellStyle(textStyle);
		}
	}

	private void writeMaturityRow(Sheet sheet, int rowIdx, CellStyle numberStyle, CellStyle textStyle,
			BigDecimal... values) {
		Row row = sheet.getRow(rowIdx);
		if (row == null) {
			row = sheet.createRow(rowIdx);
		}
		for (int i = 0; i < values.length; i++) {
			writeCell(row, 4 + i, values[i], numberStyle, textStyle);
		}
	}

	public ModelAndView getBRF2_3View(String reportId, String fromdate, String todate, String currency, String dtltype,
			Pageable pageable, String type, String version) {

		ModelAndView mv = new ModelAndView();
		sessionFactory.getCurrentSession();
		if ("ARCHIVAL".equals(type) && version != null) {
			List<CBUAE_BRF2_3_Archival_Summary_Entity> T1Master = new ArrayList<>();
			try {
				Date d1 = parseReportDate(todate);
				T1Master = BRF2_3_Archival_Summary_Repo.getdatabydateListarchival(d1, version);
			} catch (ParseException e) {
				e.printStackTrace();
			}
			mv.addObject("reportsummary", T1Master);
		} else {
			List<CBUAE_BRF2_3_Summary_Entity> T1Master = new ArrayList<>();
			try {
				Date d1 = parseReportDate(todate);
				T1Master = CBUAE_BRF2_3_SUMMARY_REPO.getdatabydateList(d1);
			} catch (ParseException e) {
				e.printStackTrace();
			}
			mv.addObject("reportsummary", T1Master);
		}

		mv.setViewName("BRF/BRF2_3");
		mv.addObject("displaymode", "summary");
		return mv;
	}

	public ModelAndView getBRF2_3currentDtl(String reportId, String fromdate, String todate, String currency,
			String dtltype, Pageable pageable, String filter, String type, String version) {

		int pageSize = pageable.getPageSize();
		int currentPage = pageable.getPageNumber();
		int totalPages = 0;

		ModelAndView mv = new ModelAndView();
		sessionFactory.getCurrentSession();
		if ("ARCHIVAL".equals(type) && version != null) {
			List<CBUAE_BRF2_3_Archival_Detail_Entity> T1Dt1 = new ArrayList<>();
			try {
				Date d1 = parseReportDate(todate);
				String rowId = null;
				String columnId = null;
				if (filter != null && filter.contains(",")) {
					String[] parts = filter.split(",");
					if (parts.length >= 2) {
						rowId = parts[0];
						columnId = parts[1];
					}
				}
				if (rowId != null && columnId != null) {
					T1Dt1 = BRF2_3_archival_detail_repo.GetDataByRowIdAndColumnId(rowId, columnId, d1, version);
				} else {
					T1Dt1 = BRF2_3_archival_detail_repo.getdatabydateList(d1, version);
				}
				mv.addObject("reportdetails", T1Dt1);
				mv.addObject("reportmaster12", T1Dt1);
			} catch (ParseException e) {
				e.printStackTrace();
			}
		} else {
			List<CBUAE_BRF2_3_Detail_Entity> T1Dt1 = new ArrayList<>();
			try {
				Date d1 = parseReportDate(todate);
				String rowId = null;
				String columnId = null;
				if (filter != null && filter.contains(",")) {
					String[] parts = filter.split(",");
					if (parts.length >= 2) {
						rowId = parts[0];
						columnId = parts[1];
					}
				}
				if (rowId != null && columnId != null) {
					T1Dt1 = CBUAE_BRF2_3_DETAIL_REPO.GetDataByRowIdAndColumnId(rowId, columnId, d1);
				} else {
					T1Dt1 = CBUAE_BRF2_3_DETAIL_REPO.getdatabydateList(d1, currentPage, pageSize);
					totalPages = CBUAE_BRF2_3_DETAIL_REPO.getdatacount(d1);
					mv.addObject("pagination", "YES");
				}
				mv.addObject("reportdetails", T1Dt1);
				mv.addObject("reportmaster12", T1Dt1);
			} catch (ParseException e) {
				e.printStackTrace();
			}
		}

		mv.setViewName("BRF/BRF2_3");
		mv.addObject("displaymode", "Details");
		mv.addObject("currentPage", currentPage);
		mv.addObject("totalPages", (int) Math.ceil((double) totalPages / 100));
		mv.addObject("reportsflag", "reportsflag");
		mv.addObject("menu", reportId);
		return mv;
	}

	public List<Object> getBRF2_3Archival() {
		List<Object> BRF2_3Archivallist = new ArrayList<>();
		try {
			BRF2_3Archivallist = BRF2_3_Archival_Summary_Repo.getbrf2_3archival();
		} catch (Exception e) {
			logger.error("Error fetching BRF2_3 Archival data", e);
		}
		return BRF2_3Archivallist;
	}

	public byte[] getBRF2_3DetailExcel(String filename, String fromdate, String todate, String currency, String dtltype,
			String type, String version) {
		try {
			logger.info("Generating Excel for BRF2_3 Details...");
			if ("ARCHIVAL".equals(type) && version != null) {
				return getBRF2_3DetailExcelARCHIVAL(filename, fromdate, todate, currency, dtltype, type, version);
			}
			XSSFWorkbook workbook = new XSSFWorkbook();
			XSSFSheet sheet = workbook.createSheet("BRF2_3Details");
			BorderStyle border = BorderStyle.THIN;

			CellStyle headerStyle = workbook.createCellStyle();
			Font headerFont = workbook.createFont();
			headerFont.setBold(true);
			headerFont.setFontHeightInPoints((short) 10);
			headerStyle.setFont(headerFont);
			headerStyle.setAlignment(HorizontalAlignment.LEFT);
			headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
			headerStyle.setBorderTop(border);
			headerStyle.setBorderBottom(border);
			headerStyle.setBorderLeft(border);
			headerStyle.setBorderRight(border);

			CellStyle rightAlignedHeaderStyle = workbook.createCellStyle();
			rightAlignedHeaderStyle.cloneStyleFrom(headerStyle);
			rightAlignedHeaderStyle.setAlignment(HorizontalAlignment.RIGHT);

			CellStyle dataStyle = workbook.createCellStyle();
			dataStyle.setAlignment(HorizontalAlignment.LEFT);
			dataStyle.setBorderTop(border);
			dataStyle.setBorderBottom(border);
			dataStyle.setBorderLeft(border);
			dataStyle.setBorderRight(border);

			CellStyle balanceStyle = workbook.createCellStyle();
			balanceStyle.setAlignment(HorizontalAlignment.RIGHT);
			balanceStyle.setDataFormat(workbook.createDataFormat().getFormat("0.000"));
			balanceStyle.setBorderTop(border);
			balanceStyle.setBorderBottom(border);
			balanceStyle.setBorderLeft(border);
			balanceStyle.setBorderRight(border);

			String[] headers = { "CUST ID", "ACCT NO", "ACCT NAME", "ACCT BALANCE", "ROWID", "COLUMNID",
					"REPORT_DATE" };
			XSSFRow headerRow = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = headerRow.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(i == 3 ? rightAlignedHeaderStyle : headerStyle);
				sheet.setColumnWidth(i, 5000);
			}

			Date parsedToDate = parseReportDate(todate);
			List<CBUAE_BRF2_3_Detail_Entity> reportData = CBUAE_BRF2_3_DETAIL_REPO.getdatabydateList(parsedToDate);
			if (reportData != null && !reportData.isEmpty()) {
				int rowIndex = 1;
				for (CBUAE_BRF2_3_Detail_Entity item : reportData) {
					XSSFRow row = sheet.createRow(rowIndex++);
					row.createCell(0).setCellValue(item.getCustId());
					row.createCell(1).setCellValue(item.getAcctNumber());
					row.createCell(2).setCellValue(item.getAcctName());
					Cell balanceCell = row.createCell(3);
					balanceCell.setCellValue(item.getAcctBalanceInAed() != null ? item.getAcctBalanceInAed().doubleValue() : 0.000);
					balanceCell.setCellStyle(balanceStyle);
					row.createCell(4).setCellValue(item.getRowId());
					row.createCell(5).setCellValue(item.getColumnId());
					row.createCell(6).setCellValue(item.getReportDate() != null
							? new SimpleDateFormat("dd-MM-yyyy").format(item.getReportDate())
							: "");
					for (int j = 0; j < 7; j++) {
						if (j != 3) {
							row.getCell(j).setCellStyle(dataStyle);
						}
					}
				}
			}

			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			workbook.write(bos);
			workbook.close();
			return bos.toByteArray();
		} catch (Exception e) {
			logger.error("Error generating BRF2_3 Detail Excel", e);
			return new byte[0];
		}
	}

	public byte[] getBRF2_3Excel(String filename, String reportId, String fromdate, String todate, String currency,
			String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting Excel generation process in memory for BRF2_3.");
		if ("ARCHIVAL".equals(type) && version != null) {
			return getBRF2_3ExcelARCHIVAL(filename, reportId, fromdate, todate, currency, dtltype, type, version);
		}
		List<CBUAE_BRF2_3_Summary_Entity> dataList = CBUAE_BRF2_3_SUMMARY_REPO.getdatabydateList(parseReportDate(todate));
		if (dataList.isEmpty()) {
			logger.warn("Service: No data found for BRF2_3 report. Returning empty result.");
			return new byte[0];
		}

		Path templatePath = Paths.get(env.getProperty("output.exportpathtemp"), filename);
		if (!Files.exists(templatePath)) {
			throw new FileNotFoundException("Template file not found at: " + templatePath.toAbsolutePath());
		}
		if (!Files.isReadable(templatePath)) {
			throw new SecurityException("Template file exists but is not readable: " + templatePath.toAbsolutePath());
		}

		try (InputStream templateInputStream = Files.newInputStream(templatePath);
				Workbook workbook = WorkbookFactory.create(templateInputStream);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {

			Sheet sheet = workbook.getSheetAt(0);
			CreationHelper createHelper = workbook.getCreationHelper();

			CellStyle textStyle = workbook.createCellStyle();
			textStyle.setBorderBottom(BorderStyle.THIN);
			textStyle.setBorderTop(BorderStyle.THIN);
			textStyle.setBorderLeft(BorderStyle.THIN);
			textStyle.setBorderRight(BorderStyle.THIN);

			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8);
			font.setFontName("Arial");

			CellStyle numberStyle = workbook.createCellStyle();
			numberStyle.setDataFormat(createHelper.createDataFormat().getFormat("0.000"));
			numberStyle.setBorderBottom(BorderStyle.THIN);
			numberStyle.setBorderTop(BorderStyle.THIN);
			numberStyle.setBorderLeft(BorderStyle.THIN);
			numberStyle.setBorderRight(BorderStyle.THIN);
			numberStyle.setFont(font);

			if (!dataList.isEmpty()) {
				for (CBUAE_BRF2_3_Summary_Entity record : dataList) {
					writeMaturityRow(sheet, 11, numberStyle, textStyle, record.getR0030_overdue(), record.getR0030_overdraft(), record.getR0030_0_7days(), record.getR0030_8_14days(), record.getR0030_15days_1months(), record.getR0030_1_2months(), record.getR0030_2_3months(), record.getR0030_3_6months(), record.getR0030_6_12months(), record.getR0030_1_3years(), record.getR0030_3_5years(), record.getR0030_5years());
					writeMaturityRow(sheet, 12, numberStyle, textStyle, record.getR0040_overdue(), record.getR0040_overdraft(), record.getR0040_0_7days(), record.getR0040_8_14days(), record.getR0040_15days_1months(), record.getR0040_1_2months(), record.getR0040_2_3months(), record.getR0040_3_6months(), record.getR0040_6_12months(), record.getR0040_1_3years(), record.getR0040_3_5years(), record.getR0040_5years());
					writeMaturityRow(sheet, 13, numberStyle, textStyle, record.getR0050_overdue(), record.getR0050_overdraft(), record.getR0050_0_7days(), record.getR0050_8_14days(), record.getR0050_15days_1months(), record.getR0050_1_2months(), record.getR0050_2_3months(), record.getR0050_3_6months(), record.getR0050_6_12months(), record.getR0050_1_3years(), record.getR0050_3_5years(), record.getR0050_5years());
					writeMaturityRow(sheet, 15, numberStyle, textStyle, record.getR0070_overdue(), record.getR0070_overdraft(), record.getR0070_0_7days(), record.getR0070_8_14days(), record.getR0070_15days_1months(), record.getR0070_1_2months(), record.getR0070_2_3months(), record.getR0070_3_6months(), record.getR0070_6_12months(), record.getR0070_1_3years(), record.getR0070_3_5years(), record.getR0070_5years());
					writeMaturityRow(sheet, 16, numberStyle, textStyle, record.getR0080_overdue(), record.getR0080_overdraft(), record.getR0080_0_7days(), record.getR0080_8_14days(), record.getR0080_15days_1months(), record.getR0080_1_2months(), record.getR0080_2_3months(), record.getR0080_3_6months(), record.getR0080_6_12months(), record.getR0080_1_3years(), record.getR0080_3_5years(), record.getR0080_5years());
					writeMaturityRow(sheet, 17, numberStyle, textStyle, record.getR0090_overdue(), record.getR0090_overdraft(), record.getR0090_0_7days(), record.getR0090_8_14days(), record.getR0090_15days_1months(), record.getR0090_1_2months(), record.getR0090_2_3months(), record.getR0090_3_6months(), record.getR0090_6_12months(), record.getR0090_1_3years(), record.getR0090_3_5years(), record.getR0090_5years());
					writeMaturityRow(sheet, 19, numberStyle, textStyle, record.getR0110_overdue(), record.getR0110_overdraft(), record.getR0110_0_7days(), record.getR0110_8_14days(), record.getR0110_15days_1months(), record.getR0110_1_2months(), record.getR0110_2_3months(), record.getR0110_3_6months(), record.getR0110_6_12months(), record.getR0110_1_3years(), record.getR0110_3_5years(), record.getR0110_5years());
					writeMaturityRow(sheet, 20, numberStyle, textStyle, record.getR0120_overdue(), record.getR0120_overdraft(), record.getR0120_0_7days(), record.getR0120_8_14days(), record.getR0120_15days_1months(), record.getR0120_1_2months(), record.getR0120_2_3months(), record.getR0120_3_6months(), record.getR0120_6_12months(), record.getR0120_1_3years(), record.getR0120_3_5years(), record.getR0120_5years());
					writeMaturityRow(sheet, 21, numberStyle, textStyle, record.getR0130_overdue(), record.getR0130_overdraft(), record.getR0130_0_7days(), record.getR0130_8_14days(), record.getR0130_15days_1months(), record.getR0130_1_2months(), record.getR0130_2_3months(), record.getR0130_3_6months(), record.getR0130_6_12months(), record.getR0130_1_3years(), record.getR0130_3_5years(), record.getR0130_5years());
					writeMaturityRow(sheet, 22, numberStyle, textStyle, record.getR0140_overdue(), record.getR0140_overdraft(), record.getR0140_0_7days(), record.getR0140_8_14days(), record.getR0140_15days_1months(), record.getR0140_1_2months(), record.getR0140_2_3months(), record.getR0140_3_6months(), record.getR0140_6_12months(), record.getR0140_1_3years(), record.getR0140_3_5years(), record.getR0140_5years());
					writeMaturityRow(sheet, 23, numberStyle, textStyle, record.getR0150_overdue(), record.getR0150_overdraft(), record.getR0150_0_7days(), record.getR0150_8_14days(), record.getR0150_15days_1months(), record.getR0150_1_2months(), record.getR0150_2_3months(), record.getR0150_3_6months(), record.getR0150_6_12months(), record.getR0150_1_3years(), record.getR0150_3_5years(), record.getR0150_5years());
					writeMaturityRow(sheet, 24, numberStyle, textStyle, record.getR0160_overdue(), record.getR0160_overdraft(), record.getR0160_0_7days(), record.getR0160_8_14days(), record.getR0160_15days_1months(), record.getR0160_1_2months(), record.getR0160_2_3months(), record.getR0160_3_6months(), record.getR0160_6_12months(), record.getR0160_1_3years(), record.getR0160_3_5years(), record.getR0160_5years());
					writeMaturityRow(sheet, 25, numberStyle, textStyle, record.getR0170_overdue(), record.getR0170_overdraft(), record.getR0170_0_7days(), record.getR0170_8_14days(), record.getR0170_15days_1months(), record.getR0170_1_2months(), record.getR0170_2_3months(), record.getR0170_3_6months(), record.getR0170_6_12months(), record.getR0170_1_3years(), record.getR0170_3_5years(), record.getR0170_5years());
					writeMaturityRow(sheet, 26, numberStyle, textStyle, record.getR0180_overdue(), record.getR0180_overdraft(), record.getR0180_0_7days(), record.getR0180_8_14days(), record.getR0180_15days_1months(), record.getR0180_1_2months(), record.getR0180_2_3months(), record.getR0180_3_6months(), record.getR0180_6_12months(), record.getR0180_1_3years(), record.getR0180_3_5years(), record.getR0180_5years());
					writeMaturityRow(sheet, 27, numberStyle, textStyle, record.getR0190_overdue(), record.getR0190_overdraft(), record.getR0190_0_7days(), record.getR0190_8_14days(), record.getR0190_15days_1months(), record.getR0190_1_2months(), record.getR0190_2_3months(), record.getR0190_3_6months(), record.getR0190_6_12months(), record.getR0190_1_3years(), record.getR0190_3_5years(), record.getR0190_5years());
					writeMaturityRow(sheet, 28, numberStyle, textStyle, record.getR0200_overdue(), record.getR0200_overdraft(), record.getR0200_0_7days(), record.getR0200_8_14days(), record.getR0200_15days_1months(), record.getR0200_1_2months(), record.getR0200_2_3months(), record.getR0200_3_6months(), record.getR0200_6_12months(), record.getR0200_1_3years(), record.getR0200_3_5years(), record.getR0200_5years());
					writeMaturityRow(sheet, 30, numberStyle, textStyle, record.getR0220_overdue(), record.getR0220_overdraft(), record.getR0220_0_7days(), record.getR0220_8_14days(), record.getR0220_15days_1months(), record.getR0220_1_2months(), record.getR0220_2_3months(), record.getR0220_3_6months(), record.getR0220_6_12months(), record.getR0220_1_3years(), record.getR0220_3_5years(), record.getR0220_5years());
					writeMaturityRow(sheet, 31, numberStyle, textStyle, record.getR0230_overdue(), record.getR0230_overdraft(), record.getR0230_0_7days(), record.getR0230_8_14days(), record.getR0230_15days_1months(), record.getR0230_1_2months(), record.getR0230_2_3months(), record.getR0230_3_6months(), record.getR0230_6_12months(), record.getR0230_1_3years(), record.getR0230_3_5years(), record.getR0230_5years());
					writeMaturityRow(sheet, 32, numberStyle, textStyle, record.getR0240_overdue(), record.getR0240_overdraft(), record.getR0240_0_7days(), record.getR0240_8_14days(), record.getR0240_15days_1months(), record.getR0240_1_2months(), record.getR0240_2_3months(), record.getR0240_3_6months(), record.getR0240_6_12months(), record.getR0240_1_3years(), record.getR0240_3_5years(), record.getR0240_5years());
					writeMaturityRow(sheet, 33, numberStyle, textStyle, record.getR0250_overdue(), record.getR0250_overdraft(), record.getR0250_0_7days(), record.getR0250_8_14days(), record.getR0250_15days_1months(), record.getR0250_1_2months(), record.getR0250_2_3months(), record.getR0250_3_6months(), record.getR0250_6_12months(), record.getR0250_1_3years(), record.getR0250_3_5years(), record.getR0250_5years());
					writeMaturityRow(sheet, 34, numberStyle, textStyle, record.getR0260_overdue(), record.getR0260_overdraft(), record.getR0260_0_7days(), record.getR0260_8_14days(), record.getR0260_15days_1months(), record.getR0260_1_2months(), record.getR0260_2_3months(), record.getR0260_3_6months(), record.getR0260_6_12months(), record.getR0260_1_3years(), record.getR0260_3_5years(), record.getR0260_5years());
					writeMaturityRow(sheet, 35, numberStyle, textStyle, record.getR0270_overdue(), record.getR0270_overdraft(), record.getR0270_0_7days(), record.getR0270_8_14days(), record.getR0270_15days_1months(), record.getR0270_1_2months(), record.getR0270_2_3months(), record.getR0270_3_6months(), record.getR0270_6_12months(), record.getR0270_1_3years(), record.getR0270_3_5years(), record.getR0270_5years());
					writeMaturityRow(sheet, 36, numberStyle, textStyle, record.getR0280_overdue(), record.getR0280_overdraft(), record.getR0280_0_7days(), record.getR0280_8_14days(), record.getR0280_15days_1months(), record.getR0280_1_2months(), record.getR0280_2_3months(), record.getR0280_3_6months(), record.getR0280_6_12months(), record.getR0280_1_3years(), record.getR0280_3_5years(), record.getR0280_5years());
					writeMaturityRow(sheet, 38, numberStyle, textStyle, record.getR0300_overdue(), record.getR0300_overdraft(), record.getR0300_0_7days(), record.getR0300_8_14days(), record.getR0300_15days_1months(), record.getR0300_1_2months(), record.getR0300_2_3months(), record.getR0300_3_6months(), record.getR0300_6_12months(), record.getR0300_1_3years(), record.getR0300_3_5years(), record.getR0300_5years());
					writeMaturityRow(sheet, 39, numberStyle, textStyle, record.getR0310_overdue(), record.getR0310_overdraft(), record.getR0310_0_7days(), record.getR0310_8_14days(), record.getR0310_15days_1months(), record.getR0310_1_2months(), record.getR0310_2_3months(), record.getR0310_3_6months(), record.getR0310_6_12months(), record.getR0310_1_3years(), record.getR0310_3_5years(), record.getR0310_5years());
					writeMaturityRow(sheet, 40, numberStyle, textStyle, record.getR0320_overdue(), record.getR0320_overdraft(), record.getR0320_0_7days(), record.getR0320_8_14days(), record.getR0320_15days_1months(), record.getR0320_1_2months(), record.getR0320_2_3months(), record.getR0320_3_6months(), record.getR0320_6_12months(), record.getR0320_1_3years(), record.getR0320_3_5years(), record.getR0320_5years());
					writeMaturityRow(sheet, 41, numberStyle, textStyle, record.getR0330_overdue(), record.getR0330_overdraft(), record.getR0330_0_7days(), record.getR0330_8_14days(), record.getR0330_15days_1months(), record.getR0330_1_2months(), record.getR0330_2_3months(), record.getR0330_3_6months(), record.getR0330_6_12months(), record.getR0330_1_3years(), record.getR0330_3_5years(), record.getR0330_5years());
					writeMaturityRow(sheet, 42, numberStyle, textStyle, record.getR0340_overdue(), record.getR0340_overdraft(), record.getR0340_0_7days(), record.getR0340_8_14days(), record.getR0340_15days_1months(), record.getR0340_1_2months(), record.getR0340_2_3months(), record.getR0340_3_6months(), record.getR0340_6_12months(), record.getR0340_1_3years(), record.getR0340_3_5years(), record.getR0340_5years());
					writeMaturityRow(sheet, 43, numberStyle, textStyle, record.getR0350_overdue(), record.getR0350_overdraft(), record.getR0350_0_7days(), record.getR0350_8_14days(), record.getR0350_15days_1months(), record.getR0350_1_2months(), record.getR0350_2_3months(), record.getR0350_3_6months(), record.getR0350_6_12months(), record.getR0350_1_3years(), record.getR0350_3_5years(), record.getR0350_5years());
					writeMaturityRow(sheet, 44, numberStyle, textStyle, record.getR0360_overdue(), record.getR0360_overdraft(), record.getR0360_0_7days(), record.getR0360_8_14days(), record.getR0360_15days_1months(), record.getR0360_1_2months(), record.getR0360_2_3months(), record.getR0360_3_6months(), record.getR0360_6_12months(), record.getR0360_1_3years(), record.getR0360_3_5years(), record.getR0360_5years());
					writeMaturityRow(sheet, 45, numberStyle, textStyle, record.getR0370_overdue(), record.getR0370_overdraft(), record.getR0370_0_7days(), record.getR0370_8_14days(), record.getR0370_15days_1months(), record.getR0370_1_2months(), record.getR0370_2_3months(), record.getR0370_3_6months(), record.getR0370_6_12months(), record.getR0370_1_3years(), record.getR0370_3_5years(), record.getR0370_5years());
					writeMaturityRow(sheet, 46, numberStyle, textStyle, record.getR0380_overdue(), record.getR0380_overdraft(), record.getR0380_0_7days(), record.getR0380_8_14days(), record.getR0380_15days_1months(), record.getR0380_1_2months(), record.getR0380_2_3months(), record.getR0380_3_6months(), record.getR0380_6_12months(), record.getR0380_1_3years(), record.getR0380_3_5years(), record.getR0380_5years());
					writeMaturityRow(sheet, 47, numberStyle, textStyle, record.getR0390_overdue(), record.getR0390_overdraft(), record.getR0390_0_7days(), record.getR0390_8_14days(), record.getR0390_15days_1months(), record.getR0390_1_2months(), record.getR0390_2_3months(), record.getR0390_3_6months(), record.getR0390_6_12months(), record.getR0390_1_3years(), record.getR0390_3_5years(), record.getR0390_5years());
					writeMaturityRow(sheet, 48, numberStyle, textStyle, record.getR0400_overdue(), record.getR0400_overdraft(), record.getR0400_0_7days(), record.getR0400_8_14days(), record.getR0400_15days_1months(), record.getR0400_1_2months(), record.getR0400_2_3months(), record.getR0400_3_6months(), record.getR0400_6_12months(), record.getR0400_1_3years(), record.getR0400_3_5years(), record.getR0400_5years());
					writeMaturityRow(sheet, 49, numberStyle, textStyle, record.getR0410_overdue(), record.getR0410_overdraft(), record.getR0410_0_7days(), record.getR0410_8_14days(), record.getR0410_15days_1months(), record.getR0410_1_2months(), record.getR0410_2_3months(), record.getR0410_3_6months(), record.getR0410_6_12months(), record.getR0410_1_3years(), record.getR0410_3_5years(), record.getR0410_5years());
					writeMaturityRow(sheet, 50, numberStyle, textStyle, record.getR0420_overdue(), record.getR0420_overdraft(), record.getR0420_0_7days(), record.getR0420_8_14days(), record.getR0420_15days_1months(), record.getR0420_1_2months(), record.getR0420_2_3months(), record.getR0420_3_6months(), record.getR0420_6_12months(), record.getR0420_1_3years(), record.getR0420_3_5years(), record.getR0420_5years());
					writeMaturityRow(sheet, 51, numberStyle, textStyle, record.getR0430_overdue(), record.getR0430_overdraft(), record.getR0430_0_7days(), record.getR0430_8_14days(), record.getR0430_15days_1months(), record.getR0430_1_2months(), record.getR0430_2_3months(), record.getR0430_3_6months(), record.getR0430_6_12months(), record.getR0430_1_3years(), record.getR0430_3_5years(), record.getR0430_5years());
					writeMaturityRow(sheet, 53, numberStyle, textStyle, record.getR0450_overdue(), record.getR0450_overdraft(), record.getR0450_0_7days(), record.getR0450_8_14days(), record.getR0450_15days_1months(), record.getR0450_1_2months(), record.getR0450_2_3months(), record.getR0450_3_6months(), record.getR0450_6_12months(), record.getR0450_1_3years(), record.getR0450_3_5years(), record.getR0450_5years());
					writeMaturityRow(sheet, 54, numberStyle, textStyle, record.getR0460_overdue(), record.getR0460_overdraft(), record.getR0460_0_7days(), record.getR0460_8_14days(), record.getR0460_15days_1months(), record.getR0460_1_2months(), record.getR0460_2_3months(), record.getR0460_3_6months(), record.getR0460_6_12months(), record.getR0460_1_3years(), record.getR0460_3_5years(), record.getR0460_5years());
					writeMaturityRow(sheet, 55, numberStyle, textStyle, record.getR0470_overdue(), record.getR0470_overdraft(), record.getR0470_0_7days(), record.getR0470_8_14days(), record.getR0470_15days_1months(), record.getR0470_1_2months(), record.getR0470_2_3months(), record.getR0470_3_6months(), record.getR0470_6_12months(), record.getR0470_1_3years(), record.getR0470_3_5years(), record.getR0470_5years());
					writeMaturityRow(sheet, 56, numberStyle, textStyle, record.getR0480_overdue(), record.getR0480_overdraft(), record.getR0480_0_7days(), record.getR0480_8_14days(), record.getR0480_15days_1months(), record.getR0480_1_2months(), record.getR0480_2_3months(), record.getR0480_3_6months(), record.getR0480_6_12months(), record.getR0480_1_3years(), record.getR0480_3_5years(), record.getR0480_5years());
					writeMaturityRow(sheet, 60, numberStyle, textStyle, record.getR0520_overdue(), record.getR0520_overdraft(), record.getR0520_0_7days(), record.getR0520_8_14days(), record.getR0520_15days_1months(), record.getR0520_1_2months(), record.getR0520_2_3months(), record.getR0520_3_6months(), record.getR0520_6_12months(), record.getR0520_1_3years(), record.getR0520_3_5years(), record.getR0520_5years());
					writeMaturityRow(sheet, 61, numberStyle, textStyle, record.getR0530_overdue(), record.getR0530_overdraft(), record.getR0530_0_7days(), record.getR0530_8_14days(), record.getR0530_15days_1months(), record.getR0530_1_2months(), record.getR0530_2_3months(), record.getR0530_3_6months(), record.getR0530_6_12months(), record.getR0530_1_3years(), record.getR0530_3_5years(), record.getR0530_5years());
					writeMaturityRow(sheet, 62, numberStyle, textStyle, record.getR0540_overdue(), record.getR0540_overdraft(), record.getR0540_0_7days(), record.getR0540_8_14days(), record.getR0540_15days_1months(), record.getR0540_1_2months(), record.getR0540_2_3months(), record.getR0540_3_6months(), record.getR0540_6_12months(), record.getR0540_1_3years(), record.getR0540_3_5years(), record.getR0540_5years());
					writeMaturityRow(sheet, 63, numberStyle, textStyle, record.getR0550_overdue(), record.getR0550_overdraft(), record.getR0550_0_7days(), record.getR0550_8_14days(), record.getR0550_15days_1months(), record.getR0550_1_2months(), record.getR0550_2_3months(), record.getR0550_3_6months(), record.getR0550_6_12months(), record.getR0550_1_3years(), record.getR0550_3_5years(), record.getR0550_5years());
					writeMaturityRow(sheet, 64, numberStyle, textStyle, record.getR0560_overdue(), record.getR0560_overdraft(), record.getR0560_0_7days(), record.getR0560_8_14days(), record.getR0560_15days_1months(), record.getR0560_1_2months(), record.getR0560_2_3months(), record.getR0560_3_6months(), record.getR0560_6_12months(), record.getR0560_1_3years(), record.getR0560_3_5years(), record.getR0560_5years());
					writeMaturityRow(sheet, 66, numberStyle, textStyle, record.getR0580_overdue(), record.getR0580_overdraft(), record.getR0580_0_7days(), record.getR0580_8_14days(), record.getR0580_15days_1months(), record.getR0580_1_2months(), record.getR0580_2_3months(), record.getR0580_3_6months(), record.getR0580_6_12months(), record.getR0580_1_3years(), record.getR0580_3_5years(), record.getR0580_5years());
					writeMaturityRow(sheet, 67, numberStyle, textStyle, record.getR0590_overdue(), record.getR0590_overdraft(), record.getR0590_0_7days(), record.getR0590_8_14days(), record.getR0590_15days_1months(), record.getR0590_1_2months(), record.getR0590_2_3months(), record.getR0590_3_6months(), record.getR0590_6_12months(), record.getR0590_1_3years(), record.getR0590_3_5years(), record.getR0590_5years());
					writeMaturityRow(sheet, 68, numberStyle, textStyle, record.getR0600_overdue(), record.getR0600_overdraft(), record.getR0600_0_7days(), record.getR0600_8_14days(), record.getR0600_15days_1months(), record.getR0600_1_2months(), record.getR0600_2_3months(), record.getR0600_3_6months(), record.getR0600_6_12months(), record.getR0600_1_3years(), record.getR0600_3_5years(), record.getR0600_5years());
					writeMaturityRow(sheet, 69, numberStyle, textStyle, record.getR0610_overdue(), record.getR0610_overdraft(), record.getR0610_0_7days(), record.getR0610_8_14days(), record.getR0610_15days_1months(), record.getR0610_1_2months(), record.getR0610_2_3months(), record.getR0610_3_6months(), record.getR0610_6_12months(), record.getR0610_1_3years(), record.getR0610_3_5years(), record.getR0610_5years());
					writeMaturityRow(sheet, 70, numberStyle, textStyle, record.getR0620_overdue(), record.getR0620_overdraft(), record.getR0620_0_7days(), record.getR0620_8_14days(), record.getR0620_15days_1months(), record.getR0620_1_2months(), record.getR0620_2_3months(), record.getR0620_3_6months(), record.getR0620_6_12months(), record.getR0620_1_3years(), record.getR0620_3_5years(), record.getR0620_5years());
					writeMaturityRow(sheet, 71, numberStyle, textStyle, record.getR0630_overdue(), record.getR0630_overdraft(), record.getR0630_0_7days(), record.getR0630_8_14days(), record.getR0630_15days_1months(), record.getR0630_1_2months(), record.getR0630_2_3months(), record.getR0630_3_6months(), record.getR0630_6_12months(), record.getR0630_1_3years(), record.getR0630_3_5years(), record.getR0630_5years());
					writeMaturityRow(sheet, 73, numberStyle, textStyle, record.getR0650_overdue(), record.getR0650_overdraft(), record.getR0650_0_7days(), record.getR0650_8_14days(), record.getR0650_15days_1months(), record.getR0650_1_2months(), record.getR0650_2_3months(), record.getR0650_3_6months(), record.getR0650_6_12months(), record.getR0650_1_3years(), record.getR0650_3_5years(), record.getR0650_5years());
					writeMaturityRow(sheet, 74, numberStyle, textStyle, record.getR0660_overdue(), record.getR0660_overdraft(), record.getR0660_0_7days(), record.getR0660_8_14days(), record.getR0660_15days_1months(), record.getR0660_1_2months(), record.getR0660_2_3months(), record.getR0660_3_6months(), record.getR0660_6_12months(), record.getR0660_1_3years(), record.getR0660_3_5years(), record.getR0660_5years());
					writeMaturityRow(sheet, 75, numberStyle, textStyle, record.getR0670_overdue(), record.getR0670_overdraft(), record.getR0670_0_7days(), record.getR0670_8_14days(), record.getR0670_15days_1months(), record.getR0670_1_2months(), record.getR0670_2_3months(), record.getR0670_3_6months(), record.getR0670_6_12months(), record.getR0670_1_3years(), record.getR0670_3_5years(), record.getR0670_5years());
					writeMaturityRow(sheet, 76, numberStyle, textStyle, record.getR0680_overdue(), record.getR0680_overdraft(), record.getR0680_0_7days(), record.getR0680_8_14days(), record.getR0680_15days_1months(), record.getR0680_1_2months(), record.getR0680_2_3months(), record.getR0680_3_6months(), record.getR0680_6_12months(), record.getR0680_1_3years(), record.getR0680_3_5years(), record.getR0680_5years());
					writeMaturityRow(sheet, 77, numberStyle, textStyle, record.getR0690_overdue(), record.getR0690_overdraft(), record.getR0690_0_7days(), record.getR0690_8_14days(), record.getR0690_15days_1months(), record.getR0690_1_2months(), record.getR0690_2_3months(), record.getR0690_3_6months(), record.getR0690_6_12months(), record.getR0690_1_3years(), record.getR0690_3_5years(), record.getR0690_5years());
				}
				workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			}

			workbook.write(out);
			return out.toByteArray();
		}
	}

	public byte[] getBRF2_3ExcelARCHIVAL(String filename, String reportId, String fromdate, String todate,
			String currency, String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting Archival Excel generation process in memory for BRF2_3.");
		List<CBUAE_BRF2_3_Archival_Summary_Entity> dataList = BRF2_3_Archival_Summary_Repo
				.getdatabydateListarchival(parseReportDate(todate), version);
		if (dataList.isEmpty()) {
			logger.warn("Service: No data found for BRF2_3 archival report. Returning empty result.");
			return new byte[0];
		}

		Path templatePath = Paths.get(env.getProperty("output.exportpathtemp"), filename);
		if (!Files.exists(templatePath)) {
			throw new FileNotFoundException("Template file not found at: " + templatePath.toAbsolutePath());
		}
		if (!Files.isReadable(templatePath)) {
			throw new SecurityException("Template file exists but is not readable: " + templatePath.toAbsolutePath());
		}

		try (InputStream templateInputStream = Files.newInputStream(templatePath);
				Workbook workbook = WorkbookFactory.create(templateInputStream);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {

			Sheet sheet = workbook.getSheetAt(0);
			CreationHelper createHelper = workbook.getCreationHelper();

			CellStyle textStyle = workbook.createCellStyle();
			textStyle.setBorderBottom(BorderStyle.THIN);
			textStyle.setBorderTop(BorderStyle.THIN);
			textStyle.setBorderLeft(BorderStyle.THIN);
			textStyle.setBorderRight(BorderStyle.THIN);

			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8);
			font.setFontName("Arial");

			CellStyle numberStyle = workbook.createCellStyle();
			numberStyle.setDataFormat(createHelper.createDataFormat().getFormat("0.000"));
			numberStyle.setBorderBottom(BorderStyle.THIN);
			numberStyle.setBorderTop(BorderStyle.THIN);
			numberStyle.setBorderLeft(BorderStyle.THIN);
			numberStyle.setBorderRight(BorderStyle.THIN);
			numberStyle.setFont(font);

			if (!dataList.isEmpty()) {
				for (CBUAE_BRF2_3_Archival_Summary_Entity record : dataList) {
					writeMaturityRow(sheet, 11, numberStyle, textStyle, record.getR0030_overdue(), record.getR0030_overdraft(), record.getR0030_0_7days(), record.getR0030_8_14days(), record.getR0030_15days_1months(), record.getR0030_1_2months(), record.getR0030_2_3months(), record.getR0030_3_6months(), record.getR0030_6_12months(), record.getR0030_1_3years(), record.getR0030_3_5years(), record.getR0030_5years());
					writeMaturityRow(sheet, 12, numberStyle, textStyle, record.getR0040_overdue(), record.getR0040_overdraft(), record.getR0040_0_7days(), record.getR0040_8_14days(), record.getR0040_15days_1months(), record.getR0040_1_2months(), record.getR0040_2_3months(), record.getR0040_3_6months(), record.getR0040_6_12months(), record.getR0040_1_3years(), record.getR0040_3_5years(), record.getR0040_5years());
					writeMaturityRow(sheet, 13, numberStyle, textStyle, record.getR0050_overdue(), record.getR0050_overdraft(), record.getR0050_0_7days(), record.getR0050_8_14days(), record.getR0050_15days_1months(), record.getR0050_1_2months(), record.getR0050_2_3months(), record.getR0050_3_6months(), record.getR0050_6_12months(), record.getR0050_1_3years(), record.getR0050_3_5years(), record.getR0050_5years());
					writeMaturityRow(sheet, 15, numberStyle, textStyle, record.getR0070_overdue(), record.getR0070_overdraft(), record.getR0070_0_7days(), record.getR0070_8_14days(), record.getR0070_15days_1months(), record.getR0070_1_2months(), record.getR0070_2_3months(), record.getR0070_3_6months(), record.getR0070_6_12months(), record.getR0070_1_3years(), record.getR0070_3_5years(), record.getR0070_5years());
					writeMaturityRow(sheet, 16, numberStyle, textStyle, record.getR0080_overdue(), record.getR0080_overdraft(), record.getR0080_0_7days(), record.getR0080_8_14days(), record.getR0080_15days_1months(), record.getR0080_1_2months(), record.getR0080_2_3months(), record.getR0080_3_6months(), record.getR0080_6_12months(), record.getR0080_1_3years(), record.getR0080_3_5years(), record.getR0080_5years());
					writeMaturityRow(sheet, 17, numberStyle, textStyle, record.getR0090_overdue(), record.getR0090_overdraft(), record.getR0090_0_7days(), record.getR0090_8_14days(), record.getR0090_15days_1months(), record.getR0090_1_2months(), record.getR0090_2_3months(), record.getR0090_3_6months(), record.getR0090_6_12months(), record.getR0090_1_3years(), record.getR0090_3_5years(), record.getR0090_5years());
					writeMaturityRow(sheet, 19, numberStyle, textStyle, record.getR0110_overdue(), record.getR0110_overdraft(), record.getR0110_0_7days(), record.getR0110_8_14days(), record.getR0110_15days_1months(), record.getR0110_1_2months(), record.getR0110_2_3months(), record.getR0110_3_6months(), record.getR0110_6_12months(), record.getR0110_1_3years(), record.getR0110_3_5years(), record.getR0110_5years());
					writeMaturityRow(sheet, 20, numberStyle, textStyle, record.getR0120_overdue(), record.getR0120_overdraft(), record.getR0120_0_7days(), record.getR0120_8_14days(), record.getR0120_15days_1months(), record.getR0120_1_2months(), record.getR0120_2_3months(), record.getR0120_3_6months(), record.getR0120_6_12months(), record.getR0120_1_3years(), record.getR0120_3_5years(), record.getR0120_5years());
					writeMaturityRow(sheet, 21, numberStyle, textStyle, record.getR0130_overdue(), record.getR0130_overdraft(), record.getR0130_0_7days(), record.getR0130_8_14days(), record.getR0130_15days_1months(), record.getR0130_1_2months(), record.getR0130_2_3months(), record.getR0130_3_6months(), record.getR0130_6_12months(), record.getR0130_1_3years(), record.getR0130_3_5years(), record.getR0130_5years());
					writeMaturityRow(sheet, 22, numberStyle, textStyle, record.getR0140_overdue(), record.getR0140_overdraft(), record.getR0140_0_7days(), record.getR0140_8_14days(), record.getR0140_15days_1months(), record.getR0140_1_2months(), record.getR0140_2_3months(), record.getR0140_3_6months(), record.getR0140_6_12months(), record.getR0140_1_3years(), record.getR0140_3_5years(), record.getR0140_5years());
					writeMaturityRow(sheet, 23, numberStyle, textStyle, record.getR0150_overdue(), record.getR0150_overdraft(), record.getR0150_0_7days(), record.getR0150_8_14days(), record.getR0150_15days_1months(), record.getR0150_1_2months(), record.getR0150_2_3months(), record.getR0150_3_6months(), record.getR0150_6_12months(), record.getR0150_1_3years(), record.getR0150_3_5years(), record.getR0150_5years());
					writeMaturityRow(sheet, 24, numberStyle, textStyle, record.getR0160_overdue(), record.getR0160_overdraft(), record.getR0160_0_7days(), record.getR0160_8_14days(), record.getR0160_15days_1months(), record.getR0160_1_2months(), record.getR0160_2_3months(), record.getR0160_3_6months(), record.getR0160_6_12months(), record.getR0160_1_3years(), record.getR0160_3_5years(), record.getR0160_5years());
					writeMaturityRow(sheet, 25, numberStyle, textStyle, record.getR0170_overdue(), record.getR0170_overdraft(), record.getR0170_0_7days(), record.getR0170_8_14days(), record.getR0170_15days_1months(), record.getR0170_1_2months(), record.getR0170_2_3months(), record.getR0170_3_6months(), record.getR0170_6_12months(), record.getR0170_1_3years(), record.getR0170_3_5years(), record.getR0170_5years());
					writeMaturityRow(sheet, 26, numberStyle, textStyle, record.getR0180_overdue(), record.getR0180_overdraft(), record.getR0180_0_7days(), record.getR0180_8_14days(), record.getR0180_15days_1months(), record.getR0180_1_2months(), record.getR0180_2_3months(), record.getR0180_3_6months(), record.getR0180_6_12months(), record.getR0180_1_3years(), record.getR0180_3_5years(), record.getR0180_5years());
					writeMaturityRow(sheet, 27, numberStyle, textStyle, record.getR0190_overdue(), record.getR0190_overdraft(), record.getR0190_0_7days(), record.getR0190_8_14days(), record.getR0190_15days_1months(), record.getR0190_1_2months(), record.getR0190_2_3months(), record.getR0190_3_6months(), record.getR0190_6_12months(), record.getR0190_1_3years(), record.getR0190_3_5years(), record.getR0190_5years());
					writeMaturityRow(sheet, 28, numberStyle, textStyle, record.getR0200_overdue(), record.getR0200_overdraft(), record.getR0200_0_7days(), record.getR0200_8_14days(), record.getR0200_15days_1months(), record.getR0200_1_2months(), record.getR0200_2_3months(), record.getR0200_3_6months(), record.getR0200_6_12months(), record.getR0200_1_3years(), record.getR0200_3_5years(), record.getR0200_5years());
					writeMaturityRow(sheet, 30, numberStyle, textStyle, record.getR0220_overdue(), record.getR0220_overdraft(), record.getR0220_0_7days(), record.getR0220_8_14days(), record.getR0220_15days_1months(), record.getR0220_1_2months(), record.getR0220_2_3months(), record.getR0220_3_6months(), record.getR0220_6_12months(), record.getR0220_1_3years(), record.getR0220_3_5years(), record.getR0220_5years());
					writeMaturityRow(sheet, 31, numberStyle, textStyle, record.getR0230_overdue(), record.getR0230_overdraft(), record.getR0230_0_7days(), record.getR0230_8_14days(), record.getR0230_15days_1months(), record.getR0230_1_2months(), record.getR0230_2_3months(), record.getR0230_3_6months(), record.getR0230_6_12months(), record.getR0230_1_3years(), record.getR0230_3_5years(), record.getR0230_5years());
					writeMaturityRow(sheet, 32, numberStyle, textStyle, record.getR0240_overdue(), record.getR0240_overdraft(), record.getR0240_0_7days(), record.getR0240_8_14days(), record.getR0240_15days_1months(), record.getR0240_1_2months(), record.getR0240_2_3months(), record.getR0240_3_6months(), record.getR0240_6_12months(), record.getR0240_1_3years(), record.getR0240_3_5years(), record.getR0240_5years());
					writeMaturityRow(sheet, 33, numberStyle, textStyle, record.getR0250_overdue(), record.getR0250_overdraft(), record.getR0250_0_7days(), record.getR0250_8_14days(), record.getR0250_15days_1months(), record.getR0250_1_2months(), record.getR0250_2_3months(), record.getR0250_3_6months(), record.getR0250_6_12months(), record.getR0250_1_3years(), record.getR0250_3_5years(), record.getR0250_5years());
					writeMaturityRow(sheet, 34, numberStyle, textStyle, record.getR0260_overdue(), record.getR0260_overdraft(), record.getR0260_0_7days(), record.getR0260_8_14days(), record.getR0260_15days_1months(), record.getR0260_1_2months(), record.getR0260_2_3months(), record.getR0260_3_6months(), record.getR0260_6_12months(), record.getR0260_1_3years(), record.getR0260_3_5years(), record.getR0260_5years());
					writeMaturityRow(sheet, 35, numberStyle, textStyle, record.getR0270_overdue(), record.getR0270_overdraft(), record.getR0270_0_7days(), record.getR0270_8_14days(), record.getR0270_15days_1months(), record.getR0270_1_2months(), record.getR0270_2_3months(), record.getR0270_3_6months(), record.getR0270_6_12months(), record.getR0270_1_3years(), record.getR0270_3_5years(), record.getR0270_5years());
					writeMaturityRow(sheet, 36, numberStyle, textStyle, record.getR0280_overdue(), record.getR0280_overdraft(), record.getR0280_0_7days(), record.getR0280_8_14days(), record.getR0280_15days_1months(), record.getR0280_1_2months(), record.getR0280_2_3months(), record.getR0280_3_6months(), record.getR0280_6_12months(), record.getR0280_1_3years(), record.getR0280_3_5years(), record.getR0280_5years());
					writeMaturityRow(sheet, 38, numberStyle, textStyle, record.getR0300_overdue(), record.getR0300_overdraft(), record.getR0300_0_7days(), record.getR0300_8_14days(), record.getR0300_15days_1months(), record.getR0300_1_2months(), record.getR0300_2_3months(), record.getR0300_3_6months(), record.getR0300_6_12months(), record.getR0300_1_3years(), record.getR0300_3_5years(), record.getR0300_5years());
					writeMaturityRow(sheet, 39, numberStyle, textStyle, record.getR0310_overdue(), record.getR0310_overdraft(), record.getR0310_0_7days(), record.getR0310_8_14days(), record.getR0310_15days_1months(), record.getR0310_1_2months(), record.getR0310_2_3months(), record.getR0310_3_6months(), record.getR0310_6_12months(), record.getR0310_1_3years(), record.getR0310_3_5years(), record.getR0310_5years());
					writeMaturityRow(sheet, 40, numberStyle, textStyle, record.getR0320_overdue(), record.getR0320_overdraft(), record.getR0320_0_7days(), record.getR0320_8_14days(), record.getR0320_15days_1months(), record.getR0320_1_2months(), record.getR0320_2_3months(), record.getR0320_3_6months(), record.getR0320_6_12months(), record.getR0320_1_3years(), record.getR0320_3_5years(), record.getR0320_5years());
					writeMaturityRow(sheet, 41, numberStyle, textStyle, record.getR0330_overdue(), record.getR0330_overdraft(), record.getR0330_0_7days(), record.getR0330_8_14days(), record.getR0330_15days_1months(), record.getR0330_1_2months(), record.getR0330_2_3months(), record.getR0330_3_6months(), record.getR0330_6_12months(), record.getR0330_1_3years(), record.getR0330_3_5years(), record.getR0330_5years());
					writeMaturityRow(sheet, 42, numberStyle, textStyle, record.getR0340_overdue(), record.getR0340_overdraft(), record.getR0340_0_7days(), record.getR0340_8_14days(), record.getR0340_15days_1months(), record.getR0340_1_2months(), record.getR0340_2_3months(), record.getR0340_3_6months(), record.getR0340_6_12months(), record.getR0340_1_3years(), record.getR0340_3_5years(), record.getR0340_5years());
					writeMaturityRow(sheet, 43, numberStyle, textStyle, record.getR0350_overdue(), record.getR0350_overdraft(), record.getR0350_0_7days(), record.getR0350_8_14days(), record.getR0350_15days_1months(), record.getR0350_1_2months(), record.getR0350_2_3months(), record.getR0350_3_6months(), record.getR0350_6_12months(), record.getR0350_1_3years(), record.getR0350_3_5years(), record.getR0350_5years());
					writeMaturityRow(sheet, 44, numberStyle, textStyle, record.getR0360_overdue(), record.getR0360_overdraft(), record.getR0360_0_7days(), record.getR0360_8_14days(), record.getR0360_15days_1months(), record.getR0360_1_2months(), record.getR0360_2_3months(), record.getR0360_3_6months(), record.getR0360_6_12months(), record.getR0360_1_3years(), record.getR0360_3_5years(), record.getR0360_5years());
					writeMaturityRow(sheet, 45, numberStyle, textStyle, record.getR0370_overdue(), record.getR0370_overdraft(), record.getR0370_0_7days(), record.getR0370_8_14days(), record.getR0370_15days_1months(), record.getR0370_1_2months(), record.getR0370_2_3months(), record.getR0370_3_6months(), record.getR0370_6_12months(), record.getR0370_1_3years(), record.getR0370_3_5years(), record.getR0370_5years());
					writeMaturityRow(sheet, 46, numberStyle, textStyle, record.getR0380_overdue(), record.getR0380_overdraft(), record.getR0380_0_7days(), record.getR0380_8_14days(), record.getR0380_15days_1months(), record.getR0380_1_2months(), record.getR0380_2_3months(), record.getR0380_3_6months(), record.getR0380_6_12months(), record.getR0380_1_3years(), record.getR0380_3_5years(), record.getR0380_5years());
					writeMaturityRow(sheet, 47, numberStyle, textStyle, record.getR0390_overdue(), record.getR0390_overdraft(), record.getR0390_0_7days(), record.getR0390_8_14days(), record.getR0390_15days_1months(), record.getR0390_1_2months(), record.getR0390_2_3months(), record.getR0390_3_6months(), record.getR0390_6_12months(), record.getR0390_1_3years(), record.getR0390_3_5years(), record.getR0390_5years());
					writeMaturityRow(sheet, 48, numberStyle, textStyle, record.getR0400_overdue(), record.getR0400_overdraft(), record.getR0400_0_7days(), record.getR0400_8_14days(), record.getR0400_15days_1months(), record.getR0400_1_2months(), record.getR0400_2_3months(), record.getR0400_3_6months(), record.getR0400_6_12months(), record.getR0400_1_3years(), record.getR0400_3_5years(), record.getR0400_5years());
					writeMaturityRow(sheet, 49, numberStyle, textStyle, record.getR0410_overdue(), record.getR0410_overdraft(), record.getR0410_0_7days(), record.getR0410_8_14days(), record.getR0410_15days_1months(), record.getR0410_1_2months(), record.getR0410_2_3months(), record.getR0410_3_6months(), record.getR0410_6_12months(), record.getR0410_1_3years(), record.getR0410_3_5years(), record.getR0410_5years());
					writeMaturityRow(sheet, 50, numberStyle, textStyle, record.getR0420_overdue(), record.getR0420_overdraft(), record.getR0420_0_7days(), record.getR0420_8_14days(), record.getR0420_15days_1months(), record.getR0420_1_2months(), record.getR0420_2_3months(), record.getR0420_3_6months(), record.getR0420_6_12months(), record.getR0420_1_3years(), record.getR0420_3_5years(), record.getR0420_5years());
					writeMaturityRow(sheet, 51, numberStyle, textStyle, record.getR0430_overdue(), record.getR0430_overdraft(), record.getR0430_0_7days(), record.getR0430_8_14days(), record.getR0430_15days_1months(), record.getR0430_1_2months(), record.getR0430_2_3months(), record.getR0430_3_6months(), record.getR0430_6_12months(), record.getR0430_1_3years(), record.getR0430_3_5years(), record.getR0430_5years());
					writeMaturityRow(sheet, 53, numberStyle, textStyle, record.getR0450_overdue(), record.getR0450_overdraft(), record.getR0450_0_7days(), record.getR0450_8_14days(), record.getR0450_15days_1months(), record.getR0450_1_2months(), record.getR0450_2_3months(), record.getR0450_3_6months(), record.getR0450_6_12months(), record.getR0450_1_3years(), record.getR0450_3_5years(), record.getR0450_5years());
					writeMaturityRow(sheet, 54, numberStyle, textStyle, record.getR0460_overdue(), record.getR0460_overdraft(), record.getR0460_0_7days(), record.getR0460_8_14days(), record.getR0460_15days_1months(), record.getR0460_1_2months(), record.getR0460_2_3months(), record.getR0460_3_6months(), record.getR0460_6_12months(), record.getR0460_1_3years(), record.getR0460_3_5years(), record.getR0460_5years());
					writeMaturityRow(sheet, 55, numberStyle, textStyle, record.getR0470_overdue(), record.getR0470_overdraft(), record.getR0470_0_7days(), record.getR0470_8_14days(), record.getR0470_15days_1months(), record.getR0470_1_2months(), record.getR0470_2_3months(), record.getR0470_3_6months(), record.getR0470_6_12months(), record.getR0470_1_3years(), record.getR0470_3_5years(), record.getR0470_5years());
					writeMaturityRow(sheet, 56, numberStyle, textStyle, record.getR0480_overdue(), record.getR0480_overdraft(), record.getR0480_0_7days(), record.getR0480_8_14days(), record.getR0480_15days_1months(), record.getR0480_1_2months(), record.getR0480_2_3months(), record.getR0480_3_6months(), record.getR0480_6_12months(), record.getR0480_1_3years(), record.getR0480_3_5years(), record.getR0480_5years());
					writeMaturityRow(sheet, 60, numberStyle, textStyle, record.getR0520_overdue(), record.getR0520_overdraft(), record.getR0520_0_7days(), record.getR0520_8_14days(), record.getR0520_15days_1months(), record.getR0520_1_2months(), record.getR0520_2_3months(), record.getR0520_3_6months(), record.getR0520_6_12months(), record.getR0520_1_3years(), record.getR0520_3_5years(), record.getR0520_5years());
					writeMaturityRow(sheet, 61, numberStyle, textStyle, record.getR0530_overdue(), record.getR0530_overdraft(), record.getR0530_0_7days(), record.getR0530_8_14days(), record.getR0530_15days_1months(), record.getR0530_1_2months(), record.getR0530_2_3months(), record.getR0530_3_6months(), record.getR0530_6_12months(), record.getR0530_1_3years(), record.getR0530_3_5years(), record.getR0530_5years());
					writeMaturityRow(sheet, 62, numberStyle, textStyle, record.getR0540_overdue(), record.getR0540_overdraft(), record.getR0540_0_7days(), record.getR0540_8_14days(), record.getR0540_15days_1months(), record.getR0540_1_2months(), record.getR0540_2_3months(), record.getR0540_3_6months(), record.getR0540_6_12months(), record.getR0540_1_3years(), record.getR0540_3_5years(), record.getR0540_5years());
					writeMaturityRow(sheet, 63, numberStyle, textStyle, record.getR0550_overdue(), record.getR0550_overdraft(), record.getR0550_0_7days(), record.getR0550_8_14days(), record.getR0550_15days_1months(), record.getR0550_1_2months(), record.getR0550_2_3months(), record.getR0550_3_6months(), record.getR0550_6_12months(), record.getR0550_1_3years(), record.getR0550_3_5years(), record.getR0550_5years());
					writeMaturityRow(sheet, 64, numberStyle, textStyle, record.getR0560_overdue(), record.getR0560_overdraft(), record.getR0560_0_7days(), record.getR0560_8_14days(), record.getR0560_15days_1months(), record.getR0560_1_2months(), record.getR0560_2_3months(), record.getR0560_3_6months(), record.getR0560_6_12months(), record.getR0560_1_3years(), record.getR0560_3_5years(), record.getR0560_5years());
					writeMaturityRow(sheet, 66, numberStyle, textStyle, record.getR0580_overdue(), record.getR0580_overdraft(), record.getR0580_0_7days(), record.getR0580_8_14days(), record.getR0580_15days_1months(), record.getR0580_1_2months(), record.getR0580_2_3months(), record.getR0580_3_6months(), record.getR0580_6_12months(), record.getR0580_1_3years(), record.getR0580_3_5years(), record.getR0580_5years());
					writeMaturityRow(sheet, 67, numberStyle, textStyle, record.getR0590_overdue(), record.getR0590_overdraft(), record.getR0590_0_7days(), record.getR0590_8_14days(), record.getR0590_15days_1months(), record.getR0590_1_2months(), record.getR0590_2_3months(), record.getR0590_3_6months(), record.getR0590_6_12months(), record.getR0590_1_3years(), record.getR0590_3_5years(), record.getR0590_5years());
					writeMaturityRow(sheet, 68, numberStyle, textStyle, record.getR0600_overdue(), record.getR0600_overdraft(), record.getR0600_0_7days(), record.getR0600_8_14days(), record.getR0600_15days_1months(), record.getR0600_1_2months(), record.getR0600_2_3months(), record.getR0600_3_6months(), record.getR0600_6_12months(), record.getR0600_1_3years(), record.getR0600_3_5years(), record.getR0600_5years());
					writeMaturityRow(sheet, 69, numberStyle, textStyle, record.getR0610_overdue(), record.getR0610_overdraft(), record.getR0610_0_7days(), record.getR0610_8_14days(), record.getR0610_15days_1months(), record.getR0610_1_2months(), record.getR0610_2_3months(), record.getR0610_3_6months(), record.getR0610_6_12months(), record.getR0610_1_3years(), record.getR0610_3_5years(), record.getR0610_5years());
					writeMaturityRow(sheet, 70, numberStyle, textStyle, record.getR0620_overdue(), record.getR0620_overdraft(), record.getR0620_0_7days(), record.getR0620_8_14days(), record.getR0620_15days_1months(), record.getR0620_1_2months(), record.getR0620_2_3months(), record.getR0620_3_6months(), record.getR0620_6_12months(), record.getR0620_1_3years(), record.getR0620_3_5years(), record.getR0620_5years());
					writeMaturityRow(sheet, 71, numberStyle, textStyle, record.getR0630_overdue(), record.getR0630_overdraft(), record.getR0630_0_7days(), record.getR0630_8_14days(), record.getR0630_15days_1months(), record.getR0630_1_2months(), record.getR0630_2_3months(), record.getR0630_3_6months(), record.getR0630_6_12months(), record.getR0630_1_3years(), record.getR0630_3_5years(), record.getR0630_5years());
					writeMaturityRow(sheet, 73, numberStyle, textStyle, record.getR0650_overdue(), record.getR0650_overdraft(), record.getR0650_0_7days(), record.getR0650_8_14days(), record.getR0650_15days_1months(), record.getR0650_1_2months(), record.getR0650_2_3months(), record.getR0650_3_6months(), record.getR0650_6_12months(), record.getR0650_1_3years(), record.getR0650_3_5years(), record.getR0650_5years());
					writeMaturityRow(sheet, 74, numberStyle, textStyle, record.getR0660_overdue(), record.getR0660_overdraft(), record.getR0660_0_7days(), record.getR0660_8_14days(), record.getR0660_15days_1months(), record.getR0660_1_2months(), record.getR0660_2_3months(), record.getR0660_3_6months(), record.getR0660_6_12months(), record.getR0660_1_3years(), record.getR0660_3_5years(), record.getR0660_5years());
					writeMaturityRow(sheet, 75, numberStyle, textStyle, record.getR0670_overdue(), record.getR0670_overdraft(), record.getR0670_0_7days(), record.getR0670_8_14days(), record.getR0670_15days_1months(), record.getR0670_1_2months(), record.getR0670_2_3months(), record.getR0670_3_6months(), record.getR0670_6_12months(), record.getR0670_1_3years(), record.getR0670_3_5years(), record.getR0670_5years());
					writeMaturityRow(sheet, 76, numberStyle, textStyle, record.getR0680_overdue(), record.getR0680_overdraft(), record.getR0680_0_7days(), record.getR0680_8_14days(), record.getR0680_15days_1months(), record.getR0680_1_2months(), record.getR0680_2_3months(), record.getR0680_3_6months(), record.getR0680_6_12months(), record.getR0680_1_3years(), record.getR0680_3_5years(), record.getR0680_5years());
					writeMaturityRow(sheet, 77, numberStyle, textStyle, record.getR0690_overdue(), record.getR0690_overdraft(), record.getR0690_0_7days(), record.getR0690_8_14days(), record.getR0690_15days_1months(), record.getR0690_1_2months(), record.getR0690_2_3months(), record.getR0690_3_6months(), record.getR0690_6_12months(), record.getR0690_1_3years(), record.getR0690_3_5years(), record.getR0690_5years());
				}
				workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			}

			workbook.write(out);
			return out.toByteArray();
		}
	}

	public byte[] getBRF2_3DetailExcelARCHIVAL(String filename, String fromdate, String todate, String currency,
			String dtltype, String type, String version) {
		try {
			logger.info("Generating Excel for BRF2_3 ARCHIVAL Details...");
			XSSFWorkbook workbook = new XSSFWorkbook();
			XSSFSheet sheet = workbook.createSheet("BRF2_3Details");
			BorderStyle border = BorderStyle.THIN;

			CellStyle headerStyle = workbook.createCellStyle();
			Font headerFont = workbook.createFont();
			headerFont.setBold(true);
			headerFont.setFontHeightInPoints((short) 10);
			headerStyle.setFont(headerFont);
			headerStyle.setAlignment(HorizontalAlignment.LEFT);
			headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
			headerStyle.setBorderTop(border);
			headerStyle.setBorderBottom(border);
			headerStyle.setBorderLeft(border);
			headerStyle.setBorderRight(border);

			CellStyle rightAlignedHeaderStyle = workbook.createCellStyle();
			rightAlignedHeaderStyle.cloneStyleFrom(headerStyle);
			rightAlignedHeaderStyle.setAlignment(HorizontalAlignment.RIGHT);

			CellStyle dataStyle = workbook.createCellStyle();
			dataStyle.setAlignment(HorizontalAlignment.LEFT);
			dataStyle.setBorderTop(border);
			dataStyle.setBorderBottom(border);
			dataStyle.setBorderLeft(border);
			dataStyle.setBorderRight(border);

			CellStyle balanceStyle = workbook.createCellStyle();
			balanceStyle.setAlignment(HorizontalAlignment.RIGHT);
			balanceStyle.setDataFormat(workbook.createDataFormat().getFormat("0.000"));
			balanceStyle.setBorderTop(border);
			balanceStyle.setBorderBottom(border);
			balanceStyle.setBorderLeft(border);
			balanceStyle.setBorderRight(border);

			String[] headers = { "CUST ID", "ACCT NO", "ACCT NAME", "ACCT BALANCE", "ROWID", "COLUMNID",
					"REPORT_DATE" };
			XSSFRow headerRow = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = headerRow.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(i == 3 ? rightAlignedHeaderStyle : headerStyle);
				sheet.setColumnWidth(i, 5000);
			}

			Date parsedToDate = parseReportDate(todate);
			List<CBUAE_BRF2_3_Archival_Detail_Entity> reportData = BRF2_3_archival_detail_repo
					.getdatabydateList(parsedToDate, version);
			if (reportData != null && !reportData.isEmpty()) {
				int rowIndex = 1;
				for (CBUAE_BRF2_3_Archival_Detail_Entity item : reportData) {
					XSSFRow row = sheet.createRow(rowIndex++);
					row.createCell(0).setCellValue(item.getCustId());
					row.createCell(1).setCellValue(item.getAcctNumber());
					row.createCell(2).setCellValue(item.getAcctName());
					Cell balanceCell = row.createCell(3);
					balanceCell.setCellValue(item.getAcctBalanceInAed() != null ? item.getAcctBalanceInAed().doubleValue() : 0.000);
					balanceCell.setCellStyle(balanceStyle);
					row.createCell(4).setCellValue(item.getRowId());
					row.createCell(5).setCellValue(item.getColumnId());
					row.createCell(6).setCellValue(item.getReportDate() != null
							? new SimpleDateFormat("dd-MM-yyyy").format(item.getReportDate())
							: "");
					for (int j = 0; j < 7; j++) {
						if (j != 3) {
							row.getCell(j).setCellStyle(dataStyle);
						}
					}
				}
			}

			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			workbook.write(bos);
			workbook.close();
			return bos.toByteArray();
		} catch (Exception e) {
			logger.error("Error generating BRF2_3 Archival Detail Excel", e);
			return new byte[0];
		}
	}

	public ModelAndView getViewOrEditPage(String custId, String acctNo, String formMode) {
		return getViewOrEditPage(custId, acctNo, formMode, null);
	}

	public ModelAndView getViewOrEditPage(String custId, String acctNo, String formMode, String reportDate) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_3");
		if (acctNo != null && !acctNo.isEmpty()) {
			try {
				List<Map<String, Object>> rows;
				if (reportDate != null && !reportDate.trim().isEmpty()) {
					Date parsedDate = parseReportDate(reportDate.trim());
					java.sql.Date sqlDate = new java.sql.Date(parsedDate.getTime());
					rows = jdbcTemplate.queryForList(
							"SELECT * FROM CBUAE_BRF2_3_DETAILTABLE WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ?",
							sqlDate, acctNo);
				} else {
					rows = jdbcTemplate.queryForList(
							"SELECT * FROM CBUAE_BRF2_3_DETAILTABLE WHERE ACCT_NUMBER = ?", acctNo);
				}
				if (!rows.isEmpty()) {
					Map<String, Object> r = rows.get(0);
					CBUAE_BRF2_3_Detail_Entity entity = new CBUAE_BRF2_3_Detail_Entity();
					entity.setCustId((String) r.get("CUST_ID"));
					entity.setAcctNumber((String) r.get("ACCT_NUMBER"));
					entity.setAcctName((String) r.get("ACCT_NAME"));
					Object bal = r.get("ACCT_BALANCE_IN_AED");
					if (bal instanceof BigDecimal) {
						entity.setAcctBalanceInAed((BigDecimal) bal);
					} else if (bal instanceof Number) {
						entity.setAcctBalanceInAed(new BigDecimal(bal.toString()));
					}
					entity.setRowId((String) r.get("ROW_ID"));
					entity.setColumnId((String) r.get("COLUMN_ID"));
					if (r.get("REPORT_DATE") instanceof Date) {
						Date rowDate = (Date) r.get("REPORT_DATE");
						entity.setReportDate(rowDate);
						mv.addObject("asondate", new SimpleDateFormat("dd/MM/yyyy").format(rowDate));
					}
					mv.addObject("BRF2_3", entity);
				}
			} catch (Exception e) {
				logger.error("Error fetching BRF2_3 detail record for ACCT_NO: {}", acctNo, e);
			}
		}
		mv.addObject("custId", custId);
		mv.addObject("acctNo", acctNo);
		mv.addObject("displaymode", "edit");
		mv.addObject("formmode", (formMode != null ? formMode : "edit"));
		return mv;
	}

	@Transactional
	public ResponseEntity<?> updateDetailEdit(HttpServletRequest request) {
		try {
			String acctNo = request.getParameter("acctNumber");
			String balanceStr = request.getParameter("acctBalanceInAed");
			String acctName = request.getParameter("acctName");
			String reportDateStr = request.getParameter("reportDate");

			logger.info("Received update for BRF2_3 ACCT_NO: {}", acctNo);
			if (acctNo == null || acctNo.isEmpty() || reportDateStr == null || reportDateStr.isEmpty()) {
				return ResponseEntity.badRequest().body("Account number or report date missing!");
			}

			Date reportDate = new SimpleDateFormat("yyyy-MM-dd").parse(reportDateStr);
			java.sql.Date sqlDate = new java.sql.Date(reportDate.getTime());

			List<Map<String, Object>> rows = jdbcTemplate.queryForList(
					"SELECT ACCT_NAME, ACCT_BALANCE_IN_AED FROM CBUAE_BRF2_3_DETAILTABLE WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ?",
					sqlDate, acctNo);
			if (rows.isEmpty()) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Record not found for update.");
			}

			Map<String, Object> existingRow = rows.get(0);
			String existingAcctName = (String) existingRow.get("ACCT_NAME");
			Object existingBalObj = existingRow.get("ACCT_BALANCE_IN_AED");
			BigDecimal existingBalance = existingBalObj instanceof BigDecimal ? (BigDecimal) existingBalObj
					: (existingBalObj instanceof Number ? new BigDecimal(existingBalObj.toString()) : null);

			boolean isChanged = false;
			String updateAcctName = existingAcctName;
			BigDecimal updateBalance = existingBalance;

			if (acctName != null && !acctName.isEmpty()
					&& (existingAcctName == null || !existingAcctName.equals(acctName))) {
				updateAcctName = acctName;
				isChanged = true;
			}
			if (balanceStr != null && !balanceStr.isEmpty()) {
				BigDecimal newBalance = new BigDecimal(balanceStr);
				if (existingBalance == null || existingBalance.compareTo(newBalance) != 0) {
					updateBalance = newBalance;
					isChanged = true;
				}
			}

			if (isChanged) {
				jdbcTemplate.update(
						"UPDATE CBUAE_BRF2_3_DETAILTABLE SET ACCT_NAME = ?, ACCT_BALANCE_IN_AED = ? WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ?",
						updateAcctName, updateBalance, sqlDate, acctNo);
				String formattedDate = new SimpleDateFormat("dd-MM-yyyy").format(reportDate);
				TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
					@Override
					public void afterCommit() {
						try {
							jdbcTemplate.update("BEGIN CBUAE_BRF2_3_SUMMARY_PROCEDURE(?); END;", formattedDate);
						} catch (Exception e) {
							logger.error("Error executing CBUAE_BRF2_3_SUMMARY_PROCEDURE after commit", e);
						}
					}
				});
				return ResponseEntity.ok("Record updated successfully!");
			}
			return ResponseEntity.ok("No changes were made.");
		} catch (Exception e) {
			logger.error("Error updating BRF2_3 record", e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body("Error updating record: " + e.getMessage());
		}
	}
}
