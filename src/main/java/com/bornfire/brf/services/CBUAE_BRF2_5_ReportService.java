package com.bornfire.brf.services;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.servlet.http.HttpServletRequest;
import javax.transaction.Transactional;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.ModelAndView;

import com.bornfire.brf.entities.*;

@Service
public class CBUAE_BRF2_5_ReportService {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF2_5_ReportService.class);

	// DB-la irukkira actual names-a check pannunga
	private static final String DETAIL_TABLE = "CBUAE_BRF2_5_DETAILTABLE";
	private static final String[] SUMMARY_TABLES = { "CBUAE_BRF2_5_SUMMARYTABLE1", "CBUAE_BRF2_5_SUMMARYTABLE2" };
	private static final String SUMMARY_PROCEDURE = "CBUAE_BRF2_5_SUMMARY_PROCEDURE";

	// Excel columns E to R
	private static final String[] COLUMNS = { "overdraft", "0_7days", "8_14days", "15days_1months", "1_2months",
			"2_3months", "3_6months", "6_12months", "1_2years", "2_3years", "3_4years", "4_5years", "5years",
			"non_interest" };

	// Summary Entity1 row codes
	private static final int[] ROWS_1 = { 30, 40, 50, 70, 80, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180, 190,
			200, 220, 230, 240, 250, 260, 270, 290, 300, 310, 320, 330, 340, 350, 360, 370, 380, 420, 430, 440, 450,
			460, 480, 490, 500 };

	// Summary Entity2 row codes
	private static final int[] ROWS_2 = { 510, 520, 530, 550, 560, 570, 580, 620, 630, 640, 650, 660, 690, 700, 710,
			720, 730 };

	@Autowired
	private Environment env;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	CBUAE_BRF2_5_Detail_Repo detailRepo;

	@Autowired
	CBUAE_BRF2_5_Summary_Repo1 summaryRepo1;

	@Autowired
	CBUAE_BRF2_5_Summary_Repo2 summaryRepo2;

	@Autowired
	CBUAE_BRF2_5_Archival_Detail_Repo archivalDetailRepo;

	@Autowired
	CBUAE_BRF2_5_Archival_Summary_Repo_1 archivalRepo1;

	@Autowired
	CBUAE_BRF2_5_Archival_Summary_Repo_2 archivalRepo2;

	// ------------------------------------------------------------ helpers

	private LocalDate parseReportDate(String value) {
		for (String pattern : new String[] { "dd-MM-yyyy", "dd-MMM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy" }) {
			try {
				DateTimeFormatter formatter = new DateTimeFormatterBuilder().parseCaseInsensitive()
						.appendPattern(pattern).toFormatter(Locale.ENGLISH);
				return LocalDate.parse(value.trim(), formatter);
			} catch (DateTimeParseException e) {
				// try next pattern
			}
		}
		throw new IllegalArgumentException("Invalid report date: " + value);
	}

	private java.sql.Date toDate(String value) {
		return java.sql.Date.valueOf(parseReportDate(value));
	}

	private boolean isArchival(String type, String version) {
		return "ARCHIVAL".equals(type) && version != null;
	}

	// ------------------------------------------------------------ summary view

	public ModelAndView getBRF2_5View(String reportId, String fromdate, String todate, String currency, String dtltype,
			Pageable pageable, String type, String version) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_5");
		java.sql.Date date = toDate(todate);
		if (isArchival(type, version)) {
			mv.addObject("reportsummary", archivalRepo1.getdatabydateListarchival(date, version));
			mv.addObject("reportsummary1", archivalRepo2.getdatabydateListarchival(date, version));
		} else {
			mv.addObject("reportsummary", summaryRepo1.getdatabydateList(date));
			mv.addObject("reportsummary1", summaryRepo2.getdatabydateList(date));
		}
		mv.addObject("displaymode", "summary");
		return mv;
	}

	// ------------------------------------------------------------ detail view

	public ModelAndView getBRF2_5currentDtl(String reportId, String fromdate, String todate, String currency,
			String dtltype, Pageable pageable, String filter, String type, String version) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_5");
		int pageSize = pageable.getPageSize();
		int currentPage = pageable.getPageNumber();
		int totalCount = 0;
		java.sql.Date date = toDate(todate);
		String[] parts = filter != null ? filter.split(",") : new String[0];
		boolean filtered = parts.length >= 2;
		List<?> details;

		if (isArchival(type, version)) {
			if (filtered) {
				details = archivalDetailRepo.GetDataByRowIdAndColumnId(parts[0], parts[1], date, version);
			} else {
				details = archivalDetailRepo.getdatabydateList(date, version, currentPage, pageSize);
				totalCount = archivalDetailRepo.getdatacount(date, version);
				mv.addObject("pagination", "YES");
			}
		} else {
			if (filtered) {
				details = detailRepo.GetDataByRowIdAndColumnId(parts[0], parts[1], date);
			} else {
				details = detailRepo.getdatabydateList(date, currentPage, pageSize);
				totalCount = detailRepo.getdatacount(date);
				mv.addObject("pagination", "YES");
			}
		}

		mv.addObject("reportdetails", details);
		mv.addObject("reportmaster12", details);
		mv.addObject("currentPage", currentPage);
		mv.addObject("totalPages", (int) Math.ceil((double) totalCount / 100));
		mv.addObject("displaymode", "Details");
		mv.addObject("reportsflag", "reportsflag");
		mv.addObject("menu", reportId);
		mv.addObject("reportid", reportId);
		mv.addObject("todate", todate);
		mv.addObject("fromdate", fromdate);
		mv.addObject("type", type);
		mv.addObject("version", version);
		return mv;
	}

	// ------------------------------------------------------------ archival list

	public List<Object> getBRF2_5Archival() {
		try {
			List<Object> merged = new ArrayList<>();
			merged.addAll(archivalRepo1.getbrf2_5archival());
			merged.addAll(archivalRepo2.getbrf2_5archival());

			Set<String> seen = new HashSet<>();
			List<Object> unique = new ArrayList<>();
			for (Object obj : merged) {
				Object[] row = (Object[]) obj;
				if (seen.add(row[0] + "_" + row[1])) {
					unique.add(row);
				}
			}
			return unique;
		} catch (Exception e) {
			logger.error("Error fetching BRF2_5 archival data", e);
			return Collections.emptyList();
		}
	}

	// ------------------------------------------------------------ summary excel
	public byte[] getBRF2_5Excel(String filename, String reportId, String fromdate, String todate, String currency,
			String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting BRF2.5 Excel generation process in memory.");

		java.sql.Date date = toDate(todate);
		boolean archival = isArchival(type, version);

		// SUMMARYTABLE1 = R0010 - R0500, SUMMARYTABLE2 = R0510 - R0710
		List<?> dataList = archival ? archivalRepo1.getdatabydateListarchival(date, version)
				: summaryRepo1.getdatabydateList(date);
		List<?> dataList1 = archival ? archivalRepo2.getdatabydateListarchival(date, version)
				: summaryRepo2.getdatabydateList(date);

		if (dataList.isEmpty()) {
			logger.warn("Service: No data found for BRF2.5 report. Returning empty result.");
			return new byte[0];
		}

		Path templatePath = Paths.get(env.getProperty("output.exportpathtemp"), filename);
		logger.info("Service: Attempting to load template from path: {}", templatePath.toAbsolutePath());

		if (!Files.exists(templatePath)) {
			throw new FileNotFoundException("Template file not found at: " + templatePath.toAbsolutePath());
		}
		if (!Files.isReadable(templatePath)) {
			throw new SecurityException(
					"Template file exists but is not readable (check permissions): " + templatePath.toAbsolutePath());
		}

		try (InputStream templateInputStream = Files.newInputStream(templatePath);
				Workbook workbook = WorkbookFactory.create(templateInputStream);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {

			Sheet sheet = workbook.getSheetAt(0);

			CellStyle textStyle = workbook.createCellStyle();
			textStyle.setBorderBottom(BorderStyle.THIN);
			textStyle.setBorderTop(BorderStyle.THIN);
			textStyle.setBorderLeft(BorderStyle.THIN);
			textStyle.setBorderRight(BorderStyle.THIN);

			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8);
			font.setFontName("Arial");

			CellStyle numberStyle = workbook.createCellStyle();
			numberStyle.cloneStyleFrom(textStyle);
			numberStyle.setFont(font);

			// Archival entity-um same field names, so summary entity-ku copy pannrom
			CBUAE_BRF2_5_Summary_Entity1 record = new CBUAE_BRF2_5_Summary_Entity1();
			org.springframework.beans.BeanUtils.copyProperties(dataList.get(0), record);
			writeBRF2_5Table1(sheet, record, numberStyle, textStyle);

			if (!dataList1.isEmpty()) {
				CBUAE_BRF2_5_Summary_Entity2 record1 = new CBUAE_BRF2_5_Summary_Entity2();
				org.springframework.beans.BeanUtils.copyProperties(dataList1.get(0), record1);
				writeBRF2_5Table2(sheet, record1, numberStyle, textStyle);
			}

			workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			workbook.write(out);

			logger.info("Service: Excel data successfully written to memory buffer ({} bytes).", out.size());
			return out.toByteArray();
		}
	}

	public byte[] getBRF2_5ExcelARCHIVAL(String filename, String reportId, String fromdate, String todate,
			String currency, String dtltype, String type, String version) throws Exception {
		return getBRF2_5Excel(filename, reportId, fromdate, todate, currency, dtltype, "ARCHIVAL", version);
	}

	private void writeBRF2_5Table1(Sheet sheet, CBUAE_BRF2_5_Summary_Entity1 record, CellStyle numberStyle,
			CellStyle textStyle) {
		Row row;

		/////////// R0020 - EXCEL ROW 11 ///////////
		row = sheet.getRow(10);
		if (row == null) {
			row = sheet.createRow(10);
		}

		// Column E: overdraft
		Cell R0020cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_overdraft() != null) {
				R0020cell4.setCellValue(record.getR0020_overdraft().doubleValue());
				R0020cell4.setCellStyle(numberStyle);
			} else {
				R0020cell4.setCellValue("");
				R0020cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0020cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_0_7days() != null) {
				R0020cell5.setCellValue(record.getR0020_0_7days().doubleValue());
				R0020cell5.setCellStyle(numberStyle);
			} else {
				R0020cell5.setCellValue("");
				R0020cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0020cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_8_14days() != null) {
				R0020cell6.setCellValue(record.getR0020_8_14days().doubleValue());
				R0020cell6.setCellStyle(numberStyle);
			} else {
				R0020cell6.setCellValue("");
				R0020cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0020cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_15days_1months() != null) {
				R0020cell7.setCellValue(record.getR0020_15days_1months().doubleValue());
				R0020cell7.setCellStyle(numberStyle);
			} else {
				R0020cell7.setCellValue("");
				R0020cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0020cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_1_2months() != null) {
				R0020cell8.setCellValue(record.getR0020_1_2months().doubleValue());
				R0020cell8.setCellStyle(numberStyle);
			} else {
				R0020cell8.setCellValue("");
				R0020cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0020cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_2_3months() != null) {
				R0020cell9.setCellValue(record.getR0020_2_3months().doubleValue());
				R0020cell9.setCellStyle(numberStyle);
			} else {
				R0020cell9.setCellValue("");
				R0020cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0020cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_3_6months() != null) {
				R0020cell10.setCellValue(record.getR0020_3_6months().doubleValue());
				R0020cell10.setCellStyle(numberStyle);
			} else {
				R0020cell10.setCellValue("");
				R0020cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0020cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_6_12months() != null) {
				R0020cell11.setCellValue(record.getR0020_6_12months().doubleValue());
				R0020cell11.setCellStyle(numberStyle);
			} else {
				R0020cell11.setCellValue("");
				R0020cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0020cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_1_2years() != null) {
				R0020cell12.setCellValue(record.getR0020_1_2years().doubleValue());
				R0020cell12.setCellStyle(numberStyle);
			} else {
				R0020cell12.setCellValue("");
				R0020cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0020cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_2_3years() != null) {
				R0020cell13.setCellValue(record.getR0020_2_3years().doubleValue());
				R0020cell13.setCellStyle(numberStyle);
			} else {
				R0020cell13.setCellValue("");
				R0020cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0020cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_3_4years() != null) {
				R0020cell14.setCellValue(record.getR0020_3_4years().doubleValue());
				R0020cell14.setCellStyle(numberStyle);
			} else {
				R0020cell14.setCellValue("");
				R0020cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0020cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_4_5years() != null) {
				R0020cell15.setCellValue(record.getR0020_4_5years().doubleValue());
				R0020cell15.setCellStyle(numberStyle);
			} else {
				R0020cell15.setCellValue("");
				R0020cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0020cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_5years() != null) {
				R0020cell16.setCellValue(record.getR0020_5years().doubleValue());
				R0020cell16.setCellStyle(numberStyle);
			} else {
				R0020cell16.setCellValue("");
				R0020cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0020cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0020cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0020_non_interest() != null) {
				R0020cell17.setCellValue(record.getR0020_non_interest().doubleValue());
				R0020cell17.setCellStyle(numberStyle);
			} else {
				R0020cell17.setCellValue("");
				R0020cell17.setCellStyle(textStyle);
			}
		}

//		/////////// R0030 - EXCEL ROW 12 ///////////
//		row = sheet.getRow(11);
//		if (row == null) {
//			row = sheet.createRow(11);
//		}
//
//		// Column E: overdraft
//		Cell R0030cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_overdraft() != null) {
//				R0030cell4.setCellValue(record.getR0030_overdraft().doubleValue());
//				R0030cell4.setCellStyle(numberStyle);
//			} else {
//				R0030cell4.setCellValue("");
//				R0030cell4.setCellStyle(textStyle);
//			}
//		}
//
//		// Column F: 0_7days
//		Cell R0030cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_0_7days() != null) {
//				R0030cell5.setCellValue(record.getR0030_0_7days().doubleValue());
//				R0030cell5.setCellStyle(numberStyle);
//			} else {
//				R0030cell5.setCellValue("");
//				R0030cell5.setCellStyle(textStyle);
//			}
//		}
//
//		// Column G: 8_14days
//		Cell R0030cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_8_14days() != null) {
//				R0030cell6.setCellValue(record.getR0030_8_14days().doubleValue());
//				R0030cell6.setCellStyle(numberStyle);
//			} else {
//				R0030cell6.setCellValue("");
//				R0030cell6.setCellStyle(textStyle);
//			}
//		}
//
//		// Column H: 15days_1months
//		Cell R0030cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_15days_1months() != null) {
//				R0030cell7.setCellValue(record.getR0030_15days_1months().doubleValue());
//				R0030cell7.setCellStyle(numberStyle);
//			} else {
//				R0030cell7.setCellValue("");
//				R0030cell7.setCellStyle(textStyle);
//			}
//		}
//
//		// Column I: 1_2months
//		Cell R0030cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_1_2months() != null) {
//				R0030cell8.setCellValue(record.getR0030_1_2months().doubleValue());
//				R0030cell8.setCellStyle(numberStyle);
//			} else {
//				R0030cell8.setCellValue("");
//				R0030cell8.setCellStyle(textStyle);
//			}
//		}
//
//		// Column J: 2_3months
//		Cell R0030cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_2_3months() != null) {
//				R0030cell9.setCellValue(record.getR0030_2_3months().doubleValue());
//				R0030cell9.setCellStyle(numberStyle);
//			} else {
//				R0030cell9.setCellValue("");
//				R0030cell9.setCellStyle(textStyle);
//			}
//		}
//
//		// Column K: 3_6months
//		Cell R0030cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_3_6months() != null) {
//				R0030cell10.setCellValue(record.getR0030_3_6months().doubleValue());
//				R0030cell10.setCellStyle(numberStyle);
//			} else {
//				R0030cell10.setCellValue("");
//				R0030cell10.setCellStyle(textStyle);
//			}
//		}
//
//		// Column L: 6_12months
//		Cell R0030cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_6_12months() != null) {
//				R0030cell11.setCellValue(record.getR0030_6_12months().doubleValue());
//				R0030cell11.setCellStyle(numberStyle);
//			} else {
//				R0030cell11.setCellValue("");
//				R0030cell11.setCellStyle(textStyle);
//			}
//		}
//
//		// Column M: 1_2years
//		Cell R0030cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_1_2years() != null) {
//				R0030cell12.setCellValue(record.getR0030_1_2years().doubleValue());
//				R0030cell12.setCellStyle(numberStyle);
//			} else {
//				R0030cell12.setCellValue("");
//				R0030cell12.setCellStyle(textStyle);
//			}
//		}
//
//		// Column N: 2_3years
//		Cell R0030cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_2_3years() != null) {
//				R0030cell13.setCellValue(record.getR0030_2_3years().doubleValue());
//				R0030cell13.setCellStyle(numberStyle);
//			} else {
//				R0030cell13.setCellValue("");
//				R0030cell13.setCellStyle(textStyle);
//			}
//		}
//
//		// Column O: 3_4years
//		Cell R0030cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_3_4years() != null) {
//				R0030cell14.setCellValue(record.getR0030_3_4years().doubleValue());
//				R0030cell14.setCellStyle(numberStyle);
//			} else {
//				R0030cell14.setCellValue("");
//				R0030cell14.setCellStyle(textStyle);
//			}
//		}
//
//		// Column P: 4_5years
//		Cell R0030cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_4_5years() != null) {
//				R0030cell15.setCellValue(record.getR0030_4_5years().doubleValue());
//				R0030cell15.setCellStyle(numberStyle);
//			} else {
//				R0030cell15.setCellValue("");
//				R0030cell15.setCellStyle(textStyle);
//			}
//		}
//
//		// Column Q: 5years
//		Cell R0030cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_5years() != null) {
//				R0030cell16.setCellValue(record.getR0030_5years().doubleValue());
//				R0030cell16.setCellStyle(numberStyle);
//			} else {
//				R0030cell16.setCellValue("");
//				R0030cell16.setCellStyle(textStyle);
//			}
//		}
//
//		// Column R: non_interest
//		Cell R0030cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
//		if (R0030cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
//			if (record.getR0030_non_interest() != null) {
//				R0030cell17.setCellValue(record.getR0030_non_interest().doubleValue());
//				R0030cell17.setCellStyle(numberStyle);
//			} else {
//				R0030cell17.setCellValue("");
//				R0030cell17.setCellStyle(textStyle);
//			}
//		}

		/////////// R0040 - EXCEL ROW 13 ///////////
		row = sheet.getRow(12);
		if (row == null) {
			row = sheet.createRow(12);
		}

		// Column E: overdraft
		Cell R0040cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_overdraft() != null) {
				R0040cell4.setCellValue(record.getR0040_overdraft().doubleValue());
				R0040cell4.setCellStyle(numberStyle);
			} else {
				R0040cell4.setCellValue("");
				R0040cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0040cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_0_7days() != null) {
				R0040cell5.setCellValue(record.getR0040_0_7days().doubleValue());
				R0040cell5.setCellStyle(numberStyle);
			} else {
				R0040cell5.setCellValue("");
				R0040cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0040cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_8_14days() != null) {
				R0040cell6.setCellValue(record.getR0040_8_14days().doubleValue());
				R0040cell6.setCellStyle(numberStyle);
			} else {
				R0040cell6.setCellValue("");
				R0040cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0040cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_15days_1months() != null) {
				R0040cell7.setCellValue(record.getR0040_15days_1months().doubleValue());
				R0040cell7.setCellStyle(numberStyle);
			} else {
				R0040cell7.setCellValue("");
				R0040cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0040cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_1_2months() != null) {
				R0040cell8.setCellValue(record.getR0040_1_2months().doubleValue());
				R0040cell8.setCellStyle(numberStyle);
			} else {
				R0040cell8.setCellValue("");
				R0040cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0040cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_2_3months() != null) {
				R0040cell9.setCellValue(record.getR0040_2_3months().doubleValue());
				R0040cell9.setCellStyle(numberStyle);
			} else {
				R0040cell9.setCellValue("");
				R0040cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0040cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_3_6months() != null) {
				R0040cell10.setCellValue(record.getR0040_3_6months().doubleValue());
				R0040cell10.setCellStyle(numberStyle);
			} else {
				R0040cell10.setCellValue("");
				R0040cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0040cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_6_12months() != null) {
				R0040cell11.setCellValue(record.getR0040_6_12months().doubleValue());
				R0040cell11.setCellStyle(numberStyle);
			} else {
				R0040cell11.setCellValue("");
				R0040cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0040cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_1_2years() != null) {
				R0040cell12.setCellValue(record.getR0040_1_2years().doubleValue());
				R0040cell12.setCellStyle(numberStyle);
			} else {
				R0040cell12.setCellValue("");
				R0040cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0040cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_2_3years() != null) {
				R0040cell13.setCellValue(record.getR0040_2_3years().doubleValue());
				R0040cell13.setCellStyle(numberStyle);
			} else {
				R0040cell13.setCellValue("");
				R0040cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0040cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_3_4years() != null) {
				R0040cell14.setCellValue(record.getR0040_3_4years().doubleValue());
				R0040cell14.setCellStyle(numberStyle);
			} else {
				R0040cell14.setCellValue("");
				R0040cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0040cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_4_5years() != null) {
				R0040cell15.setCellValue(record.getR0040_4_5years().doubleValue());
				R0040cell15.setCellStyle(numberStyle);
			} else {
				R0040cell15.setCellValue("");
				R0040cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0040cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_5years() != null) {
				R0040cell16.setCellValue(record.getR0040_5years().doubleValue());
				R0040cell16.setCellStyle(numberStyle);
			} else {
				R0040cell16.setCellValue("");
				R0040cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0040cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0040cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0040_non_interest() != null) {
				R0040cell17.setCellValue(record.getR0040_non_interest().doubleValue());
				R0040cell17.setCellStyle(numberStyle);
			} else {
				R0040cell17.setCellValue("");
				R0040cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0050 - EXCEL ROW 14 ///////////
		row = sheet.getRow(13);
		if (row == null) {
			row = sheet.createRow(13);
		}

		// Column E: overdraft
		Cell R0050cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_overdraft() != null) {
				R0050cell4.setCellValue(record.getR0050_overdraft().doubleValue());
				R0050cell4.setCellStyle(numberStyle);
			} else {
				R0050cell4.setCellValue("");
				R0050cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0050cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_0_7days() != null) {
				R0050cell5.setCellValue(record.getR0050_0_7days().doubleValue());
				R0050cell5.setCellStyle(numberStyle);
			} else {
				R0050cell5.setCellValue("");
				R0050cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0050cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_8_14days() != null) {
				R0050cell6.setCellValue(record.getR0050_8_14days().doubleValue());
				R0050cell6.setCellStyle(numberStyle);
			} else {
				R0050cell6.setCellValue("");
				R0050cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0050cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_15days_1months() != null) {
				R0050cell7.setCellValue(record.getR0050_15days_1months().doubleValue());
				R0050cell7.setCellStyle(numberStyle);
			} else {
				R0050cell7.setCellValue("");
				R0050cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0050cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_1_2months() != null) {
				R0050cell8.setCellValue(record.getR0050_1_2months().doubleValue());
				R0050cell8.setCellStyle(numberStyle);
			} else {
				R0050cell8.setCellValue("");
				R0050cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0050cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_2_3months() != null) {
				R0050cell9.setCellValue(record.getR0050_2_3months().doubleValue());
				R0050cell9.setCellStyle(numberStyle);
			} else {
				R0050cell9.setCellValue("");
				R0050cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0050cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_3_6months() != null) {
				R0050cell10.setCellValue(record.getR0050_3_6months().doubleValue());
				R0050cell10.setCellStyle(numberStyle);
			} else {
				R0050cell10.setCellValue("");
				R0050cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0050cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_6_12months() != null) {
				R0050cell11.setCellValue(record.getR0050_6_12months().doubleValue());
				R0050cell11.setCellStyle(numberStyle);
			} else {
				R0050cell11.setCellValue("");
				R0050cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0050cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_1_2years() != null) {
				R0050cell12.setCellValue(record.getR0050_1_2years().doubleValue());
				R0050cell12.setCellStyle(numberStyle);
			} else {
				R0050cell12.setCellValue("");
				R0050cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0050cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_2_3years() != null) {
				R0050cell13.setCellValue(record.getR0050_2_3years().doubleValue());
				R0050cell13.setCellStyle(numberStyle);
			} else {
				R0050cell13.setCellValue("");
				R0050cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0050cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_3_4years() != null) {
				R0050cell14.setCellValue(record.getR0050_3_4years().doubleValue());
				R0050cell14.setCellStyle(numberStyle);
			} else {
				R0050cell14.setCellValue("");
				R0050cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0050cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_4_5years() != null) {
				R0050cell15.setCellValue(record.getR0050_4_5years().doubleValue());
				R0050cell15.setCellStyle(numberStyle);
			} else {
				R0050cell15.setCellValue("");
				R0050cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0050cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_5years() != null) {
				R0050cell16.setCellValue(record.getR0050_5years().doubleValue());
				R0050cell16.setCellStyle(numberStyle);
			} else {
				R0050cell16.setCellValue("");
				R0050cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0050cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0050cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0050_non_interest() != null) {
				R0050cell17.setCellValue(record.getR0050_non_interest().doubleValue());
				R0050cell17.setCellStyle(numberStyle);
			} else {
				R0050cell17.setCellValue("");
				R0050cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0060 - EXCEL ROW 15 ///////////
		row = sheet.getRow(14);
		if (row == null) {
			row = sheet.createRow(14);
		}

		// Column E: overdraft
		Cell R0060cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_overdraft() != null) {
				R0060cell4.setCellValue(record.getR0060_overdraft().doubleValue());
				R0060cell4.setCellStyle(numberStyle);
			} else {
				R0060cell4.setCellValue("");
				R0060cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0060cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_0_7days() != null) {
				R0060cell5.setCellValue(record.getR0060_0_7days().doubleValue());
				R0060cell5.setCellStyle(numberStyle);
			} else {
				R0060cell5.setCellValue("");
				R0060cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0060cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_8_14days() != null) {
				R0060cell6.setCellValue(record.getR0060_8_14days().doubleValue());
				R0060cell6.setCellStyle(numberStyle);
			} else {
				R0060cell6.setCellValue("");
				R0060cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0060cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_15days_1months() != null) {
				R0060cell7.setCellValue(record.getR0060_15days_1months().doubleValue());
				R0060cell7.setCellStyle(numberStyle);
			} else {
				R0060cell7.setCellValue("");
				R0060cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0060cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_1_2months() != null) {
				R0060cell8.setCellValue(record.getR0060_1_2months().doubleValue());
				R0060cell8.setCellStyle(numberStyle);
			} else {
				R0060cell8.setCellValue("");
				R0060cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0060cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_2_3months() != null) {
				R0060cell9.setCellValue(record.getR0060_2_3months().doubleValue());
				R0060cell9.setCellStyle(numberStyle);
			} else {
				R0060cell9.setCellValue("");
				R0060cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0060cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_3_6months() != null) {
				R0060cell10.setCellValue(record.getR0060_3_6months().doubleValue());
				R0060cell10.setCellStyle(numberStyle);
			} else {
				R0060cell10.setCellValue("");
				R0060cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0060cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_6_12months() != null) {
				R0060cell11.setCellValue(record.getR0060_6_12months().doubleValue());
				R0060cell11.setCellStyle(numberStyle);
			} else {
				R0060cell11.setCellValue("");
				R0060cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0060cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_1_2years() != null) {
				R0060cell12.setCellValue(record.getR0060_1_2years().doubleValue());
				R0060cell12.setCellStyle(numberStyle);
			} else {
				R0060cell12.setCellValue("");
				R0060cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0060cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_2_3years() != null) {
				R0060cell13.setCellValue(record.getR0060_2_3years().doubleValue());
				R0060cell13.setCellStyle(numberStyle);
			} else {
				R0060cell13.setCellValue("");
				R0060cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0060cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_3_4years() != null) {
				R0060cell14.setCellValue(record.getR0060_3_4years().doubleValue());
				R0060cell14.setCellStyle(numberStyle);
			} else {
				R0060cell14.setCellValue("");
				R0060cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0060cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_4_5years() != null) {
				R0060cell15.setCellValue(record.getR0060_4_5years().doubleValue());
				R0060cell15.setCellStyle(numberStyle);
			} else {
				R0060cell15.setCellValue("");
				R0060cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0060cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_5years() != null) {
				R0060cell16.setCellValue(record.getR0060_5years().doubleValue());
				R0060cell16.setCellStyle(numberStyle);
			} else {
				R0060cell16.setCellValue("");
				R0060cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0060cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0060cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0060_non_interest() != null) {
				R0060cell17.setCellValue(record.getR0060_non_interest().doubleValue());
				R0060cell17.setCellStyle(numberStyle);
			} else {
				R0060cell17.setCellValue("");
				R0060cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0070 - EXCEL ROW 16 ///////////
		row = sheet.getRow(15);
		if (row == null) {
			row = sheet.createRow(15);
		}

		// Column E: overdraft
		Cell R0070cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_overdraft() != null) {
				R0070cell4.setCellValue(record.getR0070_overdraft().doubleValue());
				R0070cell4.setCellStyle(numberStyle);
			} else {
				R0070cell4.setCellValue("");
				R0070cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0070cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_0_7days() != null) {
				R0070cell5.setCellValue(record.getR0070_0_7days().doubleValue());
				R0070cell5.setCellStyle(numberStyle);
			} else {
				R0070cell5.setCellValue("");
				R0070cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0070cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_8_14days() != null) {
				R0070cell6.setCellValue(record.getR0070_8_14days().doubleValue());
				R0070cell6.setCellStyle(numberStyle);
			} else {
				R0070cell6.setCellValue("");
				R0070cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0070cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_15days_1months() != null) {
				R0070cell7.setCellValue(record.getR0070_15days_1months().doubleValue());
				R0070cell7.setCellStyle(numberStyle);
			} else {
				R0070cell7.setCellValue("");
				R0070cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0070cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_1_2months() != null) {
				R0070cell8.setCellValue(record.getR0070_1_2months().doubleValue());
				R0070cell8.setCellStyle(numberStyle);
			} else {
				R0070cell8.setCellValue("");
				R0070cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0070cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_2_3months() != null) {
				R0070cell9.setCellValue(record.getR0070_2_3months().doubleValue());
				R0070cell9.setCellStyle(numberStyle);
			} else {
				R0070cell9.setCellValue("");
				R0070cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0070cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_3_6months() != null) {
				R0070cell10.setCellValue(record.getR0070_3_6months().doubleValue());
				R0070cell10.setCellStyle(numberStyle);
			} else {
				R0070cell10.setCellValue("");
				R0070cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0070cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_6_12months() != null) {
				R0070cell11.setCellValue(record.getR0070_6_12months().doubleValue());
				R0070cell11.setCellStyle(numberStyle);
			} else {
				R0070cell11.setCellValue("");
				R0070cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0070cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_1_2years() != null) {
				R0070cell12.setCellValue(record.getR0070_1_2years().doubleValue());
				R0070cell12.setCellStyle(numberStyle);
			} else {
				R0070cell12.setCellValue("");
				R0070cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0070cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_2_3years() != null) {
				R0070cell13.setCellValue(record.getR0070_2_3years().doubleValue());
				R0070cell13.setCellStyle(numberStyle);
			} else {
				R0070cell13.setCellValue("");
				R0070cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0070cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_3_4years() != null) {
				R0070cell14.setCellValue(record.getR0070_3_4years().doubleValue());
				R0070cell14.setCellStyle(numberStyle);
			} else {
				R0070cell14.setCellValue("");
				R0070cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0070cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_4_5years() != null) {
				R0070cell15.setCellValue(record.getR0070_4_5years().doubleValue());
				R0070cell15.setCellStyle(numberStyle);
			} else {
				R0070cell15.setCellValue("");
				R0070cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0070cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_5years() != null) {
				R0070cell16.setCellValue(record.getR0070_5years().doubleValue());
				R0070cell16.setCellStyle(numberStyle);
			} else {
				R0070cell16.setCellValue("");
				R0070cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0070cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0070cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0070_non_interest() != null) {
				R0070cell17.setCellValue(record.getR0070_non_interest().doubleValue());
				R0070cell17.setCellStyle(numberStyle);
			} else {
				R0070cell17.setCellValue("");
				R0070cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0080 - EXCEL ROW 17 ///////////
		row = sheet.getRow(16);
		if (row == null) {
			row = sheet.createRow(16);
		}

		// Column E: overdraft
		Cell R0080cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_overdraft() != null) {
				R0080cell4.setCellValue(record.getR0080_overdraft().doubleValue());
				R0080cell4.setCellStyle(numberStyle);
			} else {
				R0080cell4.setCellValue("");
				R0080cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0080cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_0_7days() != null) {
				R0080cell5.setCellValue(record.getR0080_0_7days().doubleValue());
				R0080cell5.setCellStyle(numberStyle);
			} else {
				R0080cell5.setCellValue("");
				R0080cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0080cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_8_14days() != null) {
				R0080cell6.setCellValue(record.getR0080_8_14days().doubleValue());
				R0080cell6.setCellStyle(numberStyle);
			} else {
				R0080cell6.setCellValue("");
				R0080cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0080cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_15days_1months() != null) {
				R0080cell7.setCellValue(record.getR0080_15days_1months().doubleValue());
				R0080cell7.setCellStyle(numberStyle);
			} else {
				R0080cell7.setCellValue("");
				R0080cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0080cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_1_2months() != null) {
				R0080cell8.setCellValue(record.getR0080_1_2months().doubleValue());
				R0080cell8.setCellStyle(numberStyle);
			} else {
				R0080cell8.setCellValue("");
				R0080cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0080cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_2_3months() != null) {
				R0080cell9.setCellValue(record.getR0080_2_3months().doubleValue());
				R0080cell9.setCellStyle(numberStyle);
			} else {
				R0080cell9.setCellValue("");
				R0080cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0080cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_3_6months() != null) {
				R0080cell10.setCellValue(record.getR0080_3_6months().doubleValue());
				R0080cell10.setCellStyle(numberStyle);
			} else {
				R0080cell10.setCellValue("");
				R0080cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0080cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_6_12months() != null) {
				R0080cell11.setCellValue(record.getR0080_6_12months().doubleValue());
				R0080cell11.setCellStyle(numberStyle);
			} else {
				R0080cell11.setCellValue("");
				R0080cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0080cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_1_2years() != null) {
				R0080cell12.setCellValue(record.getR0080_1_2years().doubleValue());
				R0080cell12.setCellStyle(numberStyle);
			} else {
				R0080cell12.setCellValue("");
				R0080cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0080cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_2_3years() != null) {
				R0080cell13.setCellValue(record.getR0080_2_3years().doubleValue());
				R0080cell13.setCellStyle(numberStyle);
			} else {
				R0080cell13.setCellValue("");
				R0080cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0080cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_3_4years() != null) {
				R0080cell14.setCellValue(record.getR0080_3_4years().doubleValue());
				R0080cell14.setCellStyle(numberStyle);
			} else {
				R0080cell14.setCellValue("");
				R0080cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0080cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_4_5years() != null) {
				R0080cell15.setCellValue(record.getR0080_4_5years().doubleValue());
				R0080cell15.setCellStyle(numberStyle);
			} else {
				R0080cell15.setCellValue("");
				R0080cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0080cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_5years() != null) {
				R0080cell16.setCellValue(record.getR0080_5years().doubleValue());
				R0080cell16.setCellStyle(numberStyle);
			} else {
				R0080cell16.setCellValue("");
				R0080cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0080cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0080cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0080_non_interest() != null) {
				R0080cell17.setCellValue(record.getR0080_non_interest().doubleValue());
				R0080cell17.setCellStyle(numberStyle);
			} else {
				R0080cell17.setCellValue("");
				R0080cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0090 - EXCEL ROW 18 ///////////
		row = sheet.getRow(17);
		if (row == null) {
			row = sheet.createRow(17);
		}

		// Column E: overdraft
		Cell R0090cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_overdraft() != null) {
				R0090cell4.setCellValue(record.getR0090_overdraft().doubleValue());
				R0090cell4.setCellStyle(numberStyle);
			} else {
				R0090cell4.setCellValue("");
				R0090cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0090cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_0_7days() != null) {
				R0090cell5.setCellValue(record.getR0090_0_7days().doubleValue());
				R0090cell5.setCellStyle(numberStyle);
			} else {
				R0090cell5.setCellValue("");
				R0090cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0090cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_8_14days() != null) {
				R0090cell6.setCellValue(record.getR0090_8_14days().doubleValue());
				R0090cell6.setCellStyle(numberStyle);
			} else {
				R0090cell6.setCellValue("");
				R0090cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0090cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_15days_1months() != null) {
				R0090cell7.setCellValue(record.getR0090_15days_1months().doubleValue());
				R0090cell7.setCellStyle(numberStyle);
			} else {
				R0090cell7.setCellValue("");
				R0090cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0090cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_1_2months() != null) {
				R0090cell8.setCellValue(record.getR0090_1_2months().doubleValue());
				R0090cell8.setCellStyle(numberStyle);
			} else {
				R0090cell8.setCellValue("");
				R0090cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0090cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_2_3months() != null) {
				R0090cell9.setCellValue(record.getR0090_2_3months().doubleValue());
				R0090cell9.setCellStyle(numberStyle);
			} else {
				R0090cell9.setCellValue("");
				R0090cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0090cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_3_6months() != null) {
				R0090cell10.setCellValue(record.getR0090_3_6months().doubleValue());
				R0090cell10.setCellStyle(numberStyle);
			} else {
				R0090cell10.setCellValue("");
				R0090cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0090cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_6_12months() != null) {
				R0090cell11.setCellValue(record.getR0090_6_12months().doubleValue());
				R0090cell11.setCellStyle(numberStyle);
			} else {
				R0090cell11.setCellValue("");
				R0090cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0090cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_1_2years() != null) {
				R0090cell12.setCellValue(record.getR0090_1_2years().doubleValue());
				R0090cell12.setCellStyle(numberStyle);
			} else {
				R0090cell12.setCellValue("");
				R0090cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0090cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_2_3years() != null) {
				R0090cell13.setCellValue(record.getR0090_2_3years().doubleValue());
				R0090cell13.setCellStyle(numberStyle);
			} else {
				R0090cell13.setCellValue("");
				R0090cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0090cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_3_4years() != null) {
				R0090cell14.setCellValue(record.getR0090_3_4years().doubleValue());
				R0090cell14.setCellStyle(numberStyle);
			} else {
				R0090cell14.setCellValue("");
				R0090cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0090cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_4_5years() != null) {
				R0090cell15.setCellValue(record.getR0090_4_5years().doubleValue());
				R0090cell15.setCellStyle(numberStyle);
			} else {
				R0090cell15.setCellValue("");
				R0090cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0090cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_5years() != null) {
				R0090cell16.setCellValue(record.getR0090_5years().doubleValue());
				R0090cell16.setCellStyle(numberStyle);
			} else {
				R0090cell16.setCellValue("");
				R0090cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0090cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0090cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0090_non_interest() != null) {
				R0090cell17.setCellValue(record.getR0090_non_interest().doubleValue());
				R0090cell17.setCellStyle(numberStyle);
			} else {
				R0090cell17.setCellValue("");
				R0090cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0100 - EXCEL ROW 19 ///////////
		row = sheet.getRow(18);
		if (row == null) {
			row = sheet.createRow(18);
		}

		// Column E: overdraft
		Cell R0100cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_overdraft() != null) {
				R0100cell4.setCellValue(record.getR0100_overdraft().doubleValue());
				R0100cell4.setCellStyle(numberStyle);
			} else {
				R0100cell4.setCellValue("");
				R0100cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0100cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_0_7days() != null) {
				R0100cell5.setCellValue(record.getR0100_0_7days().doubleValue());
				R0100cell5.setCellStyle(numberStyle);
			} else {
				R0100cell5.setCellValue("");
				R0100cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0100cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_8_14days() != null) {
				R0100cell6.setCellValue(record.getR0100_8_14days().doubleValue());
				R0100cell6.setCellStyle(numberStyle);
			} else {
				R0100cell6.setCellValue("");
				R0100cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0100cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_15days_1months() != null) {
				R0100cell7.setCellValue(record.getR0100_15days_1months().doubleValue());
				R0100cell7.setCellStyle(numberStyle);
			} else {
				R0100cell7.setCellValue("");
				R0100cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0100cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_1_2months() != null) {
				R0100cell8.setCellValue(record.getR0100_1_2months().doubleValue());
				R0100cell8.setCellStyle(numberStyle);
			} else {
				R0100cell8.setCellValue("");
				R0100cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0100cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_2_3months() != null) {
				R0100cell9.setCellValue(record.getR0100_2_3months().doubleValue());
				R0100cell9.setCellStyle(numberStyle);
			} else {
				R0100cell9.setCellValue("");
				R0100cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0100cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_3_6months() != null) {
				R0100cell10.setCellValue(record.getR0100_3_6months().doubleValue());
				R0100cell10.setCellStyle(numberStyle);
			} else {
				R0100cell10.setCellValue("");
				R0100cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0100cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_6_12months() != null) {
				R0100cell11.setCellValue(record.getR0100_6_12months().doubleValue());
				R0100cell11.setCellStyle(numberStyle);
			} else {
				R0100cell11.setCellValue("");
				R0100cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0100cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_1_2years() != null) {
				R0100cell12.setCellValue(record.getR0100_1_2years().doubleValue());
				R0100cell12.setCellStyle(numberStyle);
			} else {
				R0100cell12.setCellValue("");
				R0100cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0100cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_2_3years() != null) {
				R0100cell13.setCellValue(record.getR0100_2_3years().doubleValue());
				R0100cell13.setCellStyle(numberStyle);
			} else {
				R0100cell13.setCellValue("");
				R0100cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0100cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_3_4years() != null) {
				R0100cell14.setCellValue(record.getR0100_3_4years().doubleValue());
				R0100cell14.setCellStyle(numberStyle);
			} else {
				R0100cell14.setCellValue("");
				R0100cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0100cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_4_5years() != null) {
				R0100cell15.setCellValue(record.getR0100_4_5years().doubleValue());
				R0100cell15.setCellStyle(numberStyle);
			} else {
				R0100cell15.setCellValue("");
				R0100cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0100cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_5years() != null) {
				R0100cell16.setCellValue(record.getR0100_5years().doubleValue());
				R0100cell16.setCellStyle(numberStyle);
			} else {
				R0100cell16.setCellValue("");
				R0100cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0100cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0100cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0100_non_interest() != null) {
				R0100cell17.setCellValue(record.getR0100_non_interest().doubleValue());
				R0100cell17.setCellStyle(numberStyle);
			} else {
				R0100cell17.setCellValue("");
				R0100cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0110 - EXCEL ROW 20 ///////////
		row = sheet.getRow(19);
		if (row == null) {
			row = sheet.createRow(19);
		}

		// Column E: overdraft
		Cell R0110cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_overdraft() != null) {
				R0110cell4.setCellValue(record.getR0110_overdraft().doubleValue());
				R0110cell4.setCellStyle(numberStyle);
			} else {
				R0110cell4.setCellValue("");
				R0110cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0110cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_0_7days() != null) {
				R0110cell5.setCellValue(record.getR0110_0_7days().doubleValue());
				R0110cell5.setCellStyle(numberStyle);
			} else {
				R0110cell5.setCellValue("");
				R0110cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0110cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_8_14days() != null) {
				R0110cell6.setCellValue(record.getR0110_8_14days().doubleValue());
				R0110cell6.setCellStyle(numberStyle);
			} else {
				R0110cell6.setCellValue("");
				R0110cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0110cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_15days_1months() != null) {
				R0110cell7.setCellValue(record.getR0110_15days_1months().doubleValue());
				R0110cell7.setCellStyle(numberStyle);
			} else {
				R0110cell7.setCellValue("");
				R0110cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0110cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_1_2months() != null) {
				R0110cell8.setCellValue(record.getR0110_1_2months().doubleValue());
				R0110cell8.setCellStyle(numberStyle);
			} else {
				R0110cell8.setCellValue("");
				R0110cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0110cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_2_3months() != null) {
				R0110cell9.setCellValue(record.getR0110_2_3months().doubleValue());
				R0110cell9.setCellStyle(numberStyle);
			} else {
				R0110cell9.setCellValue("");
				R0110cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0110cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_3_6months() != null) {
				R0110cell10.setCellValue(record.getR0110_3_6months().doubleValue());
				R0110cell10.setCellStyle(numberStyle);
			} else {
				R0110cell10.setCellValue("");
				R0110cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0110cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_6_12months() != null) {
				R0110cell11.setCellValue(record.getR0110_6_12months().doubleValue());
				R0110cell11.setCellStyle(numberStyle);
			} else {
				R0110cell11.setCellValue("");
				R0110cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0110cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_1_2years() != null) {
				R0110cell12.setCellValue(record.getR0110_1_2years().doubleValue());
				R0110cell12.setCellStyle(numberStyle);
			} else {
				R0110cell12.setCellValue("");
				R0110cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0110cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_2_3years() != null) {
				R0110cell13.setCellValue(record.getR0110_2_3years().doubleValue());
				R0110cell13.setCellStyle(numberStyle);
			} else {
				R0110cell13.setCellValue("");
				R0110cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0110cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_3_4years() != null) {
				R0110cell14.setCellValue(record.getR0110_3_4years().doubleValue());
				R0110cell14.setCellStyle(numberStyle);
			} else {
				R0110cell14.setCellValue("");
				R0110cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0110cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_4_5years() != null) {
				R0110cell15.setCellValue(record.getR0110_4_5years().doubleValue());
				R0110cell15.setCellStyle(numberStyle);
			} else {
				R0110cell15.setCellValue("");
				R0110cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0110cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_5years() != null) {
				R0110cell16.setCellValue(record.getR0110_5years().doubleValue());
				R0110cell16.setCellStyle(numberStyle);
			} else {
				R0110cell16.setCellValue("");
				R0110cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0110cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0110cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0110_non_interest() != null) {
				R0110cell17.setCellValue(record.getR0110_non_interest().doubleValue());
				R0110cell17.setCellStyle(numberStyle);
			} else {
				R0110cell17.setCellValue("");
				R0110cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0120 - EXCEL ROW 21 ///////////
		row = sheet.getRow(20);
		if (row == null) {
			row = sheet.createRow(20);
		}

		// Column E: overdraft
		Cell R0120cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_overdraft() != null) {
				R0120cell4.setCellValue(record.getR0120_overdraft().doubleValue());
				R0120cell4.setCellStyle(numberStyle);
			} else {
				R0120cell4.setCellValue("");
				R0120cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0120cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_0_7days() != null) {
				R0120cell5.setCellValue(record.getR0120_0_7days().doubleValue());
				R0120cell5.setCellStyle(numberStyle);
			} else {
				R0120cell5.setCellValue("");
				R0120cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0120cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_8_14days() != null) {
				R0120cell6.setCellValue(record.getR0120_8_14days().doubleValue());
				R0120cell6.setCellStyle(numberStyle);
			} else {
				R0120cell6.setCellValue("");
				R0120cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0120cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_15days_1months() != null) {
				R0120cell7.setCellValue(record.getR0120_15days_1months().doubleValue());
				R0120cell7.setCellStyle(numberStyle);
			} else {
				R0120cell7.setCellValue("");
				R0120cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0120cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_1_2months() != null) {
				R0120cell8.setCellValue(record.getR0120_1_2months().doubleValue());
				R0120cell8.setCellStyle(numberStyle);
			} else {
				R0120cell8.setCellValue("");
				R0120cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0120cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_2_3months() != null) {
				R0120cell9.setCellValue(record.getR0120_2_3months().doubleValue());
				R0120cell9.setCellStyle(numberStyle);
			} else {
				R0120cell9.setCellValue("");
				R0120cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0120cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_3_6months() != null) {
				R0120cell10.setCellValue(record.getR0120_3_6months().doubleValue());
				R0120cell10.setCellStyle(numberStyle);
			} else {
				R0120cell10.setCellValue("");
				R0120cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0120cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_6_12months() != null) {
				R0120cell11.setCellValue(record.getR0120_6_12months().doubleValue());
				R0120cell11.setCellStyle(numberStyle);
			} else {
				R0120cell11.setCellValue("");
				R0120cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0120cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_1_2years() != null) {
				R0120cell12.setCellValue(record.getR0120_1_2years().doubleValue());
				R0120cell12.setCellStyle(numberStyle);
			} else {
				R0120cell12.setCellValue("");
				R0120cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0120cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_2_3years() != null) {
				R0120cell13.setCellValue(record.getR0120_2_3years().doubleValue());
				R0120cell13.setCellStyle(numberStyle);
			} else {
				R0120cell13.setCellValue("");
				R0120cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0120cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_3_4years() != null) {
				R0120cell14.setCellValue(record.getR0120_3_4years().doubleValue());
				R0120cell14.setCellStyle(numberStyle);
			} else {
				R0120cell14.setCellValue("");
				R0120cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0120cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_4_5years() != null) {
				R0120cell15.setCellValue(record.getR0120_4_5years().doubleValue());
				R0120cell15.setCellStyle(numberStyle);
			} else {
				R0120cell15.setCellValue("");
				R0120cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0120cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_5years() != null) {
				R0120cell16.setCellValue(record.getR0120_5years().doubleValue());
				R0120cell16.setCellStyle(numberStyle);
			} else {
				R0120cell16.setCellValue("");
				R0120cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0120cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0120cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0120_non_interest() != null) {
				R0120cell17.setCellValue(record.getR0120_non_interest().doubleValue());
				R0120cell17.setCellStyle(numberStyle);
			} else {
				R0120cell17.setCellValue("");
				R0120cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0130 - EXCEL ROW 22 ///////////
		row = sheet.getRow(21);
		if (row == null) {
			row = sheet.createRow(21);
		}

		// Column E: overdraft
		Cell R0130cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_overdraft() != null) {
				R0130cell4.setCellValue(record.getR0130_overdraft().doubleValue());
				R0130cell4.setCellStyle(numberStyle);
			} else {
				R0130cell4.setCellValue("");
				R0130cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0130cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_0_7days() != null) {
				R0130cell5.setCellValue(record.getR0130_0_7days().doubleValue());
				R0130cell5.setCellStyle(numberStyle);
			} else {
				R0130cell5.setCellValue("");
				R0130cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0130cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_8_14days() != null) {
				R0130cell6.setCellValue(record.getR0130_8_14days().doubleValue());
				R0130cell6.setCellStyle(numberStyle);
			} else {
				R0130cell6.setCellValue("");
				R0130cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0130cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_15days_1months() != null) {
				R0130cell7.setCellValue(record.getR0130_15days_1months().doubleValue());
				R0130cell7.setCellStyle(numberStyle);
			} else {
				R0130cell7.setCellValue("");
				R0130cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0130cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_1_2months() != null) {
				R0130cell8.setCellValue(record.getR0130_1_2months().doubleValue());
				R0130cell8.setCellStyle(numberStyle);
			} else {
				R0130cell8.setCellValue("");
				R0130cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0130cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_2_3months() != null) {
				R0130cell9.setCellValue(record.getR0130_2_3months().doubleValue());
				R0130cell9.setCellStyle(numberStyle);
			} else {
				R0130cell9.setCellValue("");
				R0130cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0130cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_3_6months() != null) {
				R0130cell10.setCellValue(record.getR0130_3_6months().doubleValue());
				R0130cell10.setCellStyle(numberStyle);
			} else {
				R0130cell10.setCellValue("");
				R0130cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0130cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_6_12months() != null) {
				R0130cell11.setCellValue(record.getR0130_6_12months().doubleValue());
				R0130cell11.setCellStyle(numberStyle);
			} else {
				R0130cell11.setCellValue("");
				R0130cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0130cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_1_2years() != null) {
				R0130cell12.setCellValue(record.getR0130_1_2years().doubleValue());
				R0130cell12.setCellStyle(numberStyle);
			} else {
				R0130cell12.setCellValue("");
				R0130cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0130cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_2_3years() != null) {
				R0130cell13.setCellValue(record.getR0130_2_3years().doubleValue());
				R0130cell13.setCellStyle(numberStyle);
			} else {
				R0130cell13.setCellValue("");
				R0130cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0130cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_3_4years() != null) {
				R0130cell14.setCellValue(record.getR0130_3_4years().doubleValue());
				R0130cell14.setCellStyle(numberStyle);
			} else {
				R0130cell14.setCellValue("");
				R0130cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0130cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_4_5years() != null) {
				R0130cell15.setCellValue(record.getR0130_4_5years().doubleValue());
				R0130cell15.setCellStyle(numberStyle);
			} else {
				R0130cell15.setCellValue("");
				R0130cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0130cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_5years() != null) {
				R0130cell16.setCellValue(record.getR0130_5years().doubleValue());
				R0130cell16.setCellStyle(numberStyle);
			} else {
				R0130cell16.setCellValue("");
				R0130cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0130cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0130cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0130_non_interest() != null) {
				R0130cell17.setCellValue(record.getR0130_non_interest().doubleValue());
				R0130cell17.setCellStyle(numberStyle);
			} else {
				R0130cell17.setCellValue("");
				R0130cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0140 - EXCEL ROW 23 ///////////
		row = sheet.getRow(22);
		if (row == null) {
			row = sheet.createRow(22);
		}

		// Column E: overdraft
		Cell R0140cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_overdraft() != null) {
				R0140cell4.setCellValue(record.getR0140_overdraft().doubleValue());
				R0140cell4.setCellStyle(numberStyle);
			} else {
				R0140cell4.setCellValue("");
				R0140cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0140cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_0_7days() != null) {
				R0140cell5.setCellValue(record.getR0140_0_7days().doubleValue());
				R0140cell5.setCellStyle(numberStyle);
			} else {
				R0140cell5.setCellValue("");
				R0140cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0140cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_8_14days() != null) {
				R0140cell6.setCellValue(record.getR0140_8_14days().doubleValue());
				R0140cell6.setCellStyle(numberStyle);
			} else {
				R0140cell6.setCellValue("");
				R0140cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0140cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_15days_1months() != null) {
				R0140cell7.setCellValue(record.getR0140_15days_1months().doubleValue());
				R0140cell7.setCellStyle(numberStyle);
			} else {
				R0140cell7.setCellValue("");
				R0140cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0140cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_1_2months() != null) {
				R0140cell8.setCellValue(record.getR0140_1_2months().doubleValue());
				R0140cell8.setCellStyle(numberStyle);
			} else {
				R0140cell8.setCellValue("");
				R0140cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0140cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_2_3months() != null) {
				R0140cell9.setCellValue(record.getR0140_2_3months().doubleValue());
				R0140cell9.setCellStyle(numberStyle);
			} else {
				R0140cell9.setCellValue("");
				R0140cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0140cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_3_6months() != null) {
				R0140cell10.setCellValue(record.getR0140_3_6months().doubleValue());
				R0140cell10.setCellStyle(numberStyle);
			} else {
				R0140cell10.setCellValue("");
				R0140cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0140cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_6_12months() != null) {
				R0140cell11.setCellValue(record.getR0140_6_12months().doubleValue());
				R0140cell11.setCellStyle(numberStyle);
			} else {
				R0140cell11.setCellValue("");
				R0140cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0140cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_1_2years() != null) {
				R0140cell12.setCellValue(record.getR0140_1_2years().doubleValue());
				R0140cell12.setCellStyle(numberStyle);
			} else {
				R0140cell12.setCellValue("");
				R0140cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0140cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_2_3years() != null) {
				R0140cell13.setCellValue(record.getR0140_2_3years().doubleValue());
				R0140cell13.setCellStyle(numberStyle);
			} else {
				R0140cell13.setCellValue("");
				R0140cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0140cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_3_4years() != null) {
				R0140cell14.setCellValue(record.getR0140_3_4years().doubleValue());
				R0140cell14.setCellStyle(numberStyle);
			} else {
				R0140cell14.setCellValue("");
				R0140cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0140cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_4_5years() != null) {
				R0140cell15.setCellValue(record.getR0140_4_5years().doubleValue());
				R0140cell15.setCellStyle(numberStyle);
			} else {
				R0140cell15.setCellValue("");
				R0140cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0140cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_5years() != null) {
				R0140cell16.setCellValue(record.getR0140_5years().doubleValue());
				R0140cell16.setCellStyle(numberStyle);
			} else {
				R0140cell16.setCellValue("");
				R0140cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0140cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0140cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0140_non_interest() != null) {
				R0140cell17.setCellValue(record.getR0140_non_interest().doubleValue());
				R0140cell17.setCellStyle(numberStyle);
			} else {
				R0140cell17.setCellValue("");
				R0140cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0150 - EXCEL ROW 24 ///////////
		row = sheet.getRow(23);
		if (row == null) {
			row = sheet.createRow(23);
		}

		// Column E: overdraft
		Cell R0150cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_overdraft() != null) {
				R0150cell4.setCellValue(record.getR0150_overdraft().doubleValue());
				R0150cell4.setCellStyle(numberStyle);
			} else {
				R0150cell4.setCellValue("");
				R0150cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0150cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_0_7days() != null) {
				R0150cell5.setCellValue(record.getR0150_0_7days().doubleValue());
				R0150cell5.setCellStyle(numberStyle);
			} else {
				R0150cell5.setCellValue("");
				R0150cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0150cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_8_14days() != null) {
				R0150cell6.setCellValue(record.getR0150_8_14days().doubleValue());
				R0150cell6.setCellStyle(numberStyle);
			} else {
				R0150cell6.setCellValue("");
				R0150cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0150cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_15days_1months() != null) {
				R0150cell7.setCellValue(record.getR0150_15days_1months().doubleValue());
				R0150cell7.setCellStyle(numberStyle);
			} else {
				R0150cell7.setCellValue("");
				R0150cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0150cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_1_2months() != null) {
				R0150cell8.setCellValue(record.getR0150_1_2months().doubleValue());
				R0150cell8.setCellStyle(numberStyle);
			} else {
				R0150cell8.setCellValue("");
				R0150cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0150cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_2_3months() != null) {
				R0150cell9.setCellValue(record.getR0150_2_3months().doubleValue());
				R0150cell9.setCellStyle(numberStyle);
			} else {
				R0150cell9.setCellValue("");
				R0150cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0150cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_3_6months() != null) {
				R0150cell10.setCellValue(record.getR0150_3_6months().doubleValue());
				R0150cell10.setCellStyle(numberStyle);
			} else {
				R0150cell10.setCellValue("");
				R0150cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0150cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_6_12months() != null) {
				R0150cell11.setCellValue(record.getR0150_6_12months().doubleValue());
				R0150cell11.setCellStyle(numberStyle);
			} else {
				R0150cell11.setCellValue("");
				R0150cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0150cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_1_2years() != null) {
				R0150cell12.setCellValue(record.getR0150_1_2years().doubleValue());
				R0150cell12.setCellStyle(numberStyle);
			} else {
				R0150cell12.setCellValue("");
				R0150cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0150cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_2_3years() != null) {
				R0150cell13.setCellValue(record.getR0150_2_3years().doubleValue());
				R0150cell13.setCellStyle(numberStyle);
			} else {
				R0150cell13.setCellValue("");
				R0150cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0150cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_3_4years() != null) {
				R0150cell14.setCellValue(record.getR0150_3_4years().doubleValue());
				R0150cell14.setCellStyle(numberStyle);
			} else {
				R0150cell14.setCellValue("");
				R0150cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0150cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_4_5years() != null) {
				R0150cell15.setCellValue(record.getR0150_4_5years().doubleValue());
				R0150cell15.setCellStyle(numberStyle);
			} else {
				R0150cell15.setCellValue("");
				R0150cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0150cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_5years() != null) {
				R0150cell16.setCellValue(record.getR0150_5years().doubleValue());
				R0150cell16.setCellStyle(numberStyle);
			} else {
				R0150cell16.setCellValue("");
				R0150cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0150cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0150cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0150_non_interest() != null) {
				R0150cell17.setCellValue(record.getR0150_non_interest().doubleValue());
				R0150cell17.setCellStyle(numberStyle);
			} else {
				R0150cell17.setCellValue("");
				R0150cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0160 - EXCEL ROW 25 ///////////
		row = sheet.getRow(24);
		if (row == null) {
			row = sheet.createRow(24);
		}

		// Column E: overdraft
		Cell R0160cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_overdraft() != null) {
				R0160cell4.setCellValue(record.getR0160_overdraft().doubleValue());
				R0160cell4.setCellStyle(numberStyle);
			} else {
				R0160cell4.setCellValue("");
				R0160cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0160cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_0_7days() != null) {
				R0160cell5.setCellValue(record.getR0160_0_7days().doubleValue());
				R0160cell5.setCellStyle(numberStyle);
			} else {
				R0160cell5.setCellValue("");
				R0160cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0160cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_8_14days() != null) {
				R0160cell6.setCellValue(record.getR0160_8_14days().doubleValue());
				R0160cell6.setCellStyle(numberStyle);
			} else {
				R0160cell6.setCellValue("");
				R0160cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0160cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_15days_1months() != null) {
				R0160cell7.setCellValue(record.getR0160_15days_1months().doubleValue());
				R0160cell7.setCellStyle(numberStyle);
			} else {
				R0160cell7.setCellValue("");
				R0160cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0160cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_1_2months() != null) {
				R0160cell8.setCellValue(record.getR0160_1_2months().doubleValue());
				R0160cell8.setCellStyle(numberStyle);
			} else {
				R0160cell8.setCellValue("");
				R0160cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0160cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_2_3months() != null) {
				R0160cell9.setCellValue(record.getR0160_2_3months().doubleValue());
				R0160cell9.setCellStyle(numberStyle);
			} else {
				R0160cell9.setCellValue("");
				R0160cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0160cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_3_6months() != null) {
				R0160cell10.setCellValue(record.getR0160_3_6months().doubleValue());
				R0160cell10.setCellStyle(numberStyle);
			} else {
				R0160cell10.setCellValue("");
				R0160cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0160cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_6_12months() != null) {
				R0160cell11.setCellValue(record.getR0160_6_12months().doubleValue());
				R0160cell11.setCellStyle(numberStyle);
			} else {
				R0160cell11.setCellValue("");
				R0160cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0160cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_1_2years() != null) {
				R0160cell12.setCellValue(record.getR0160_1_2years().doubleValue());
				R0160cell12.setCellStyle(numberStyle);
			} else {
				R0160cell12.setCellValue("");
				R0160cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0160cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_2_3years() != null) {
				R0160cell13.setCellValue(record.getR0160_2_3years().doubleValue());
				R0160cell13.setCellStyle(numberStyle);
			} else {
				R0160cell13.setCellValue("");
				R0160cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0160cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_3_4years() != null) {
				R0160cell14.setCellValue(record.getR0160_3_4years().doubleValue());
				R0160cell14.setCellStyle(numberStyle);
			} else {
				R0160cell14.setCellValue("");
				R0160cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0160cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_4_5years() != null) {
				R0160cell15.setCellValue(record.getR0160_4_5years().doubleValue());
				R0160cell15.setCellStyle(numberStyle);
			} else {
				R0160cell15.setCellValue("");
				R0160cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0160cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_5years() != null) {
				R0160cell16.setCellValue(record.getR0160_5years().doubleValue());
				R0160cell16.setCellStyle(numberStyle);
			} else {
				R0160cell16.setCellValue("");
				R0160cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0160cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0160cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0160_non_interest() != null) {
				R0160cell17.setCellValue(record.getR0160_non_interest().doubleValue());
				R0160cell17.setCellStyle(numberStyle);
			} else {
				R0160cell17.setCellValue("");
				R0160cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0170 - EXCEL ROW 26 ///////////
		row = sheet.getRow(25);
		if (row == null) {
			row = sheet.createRow(25);
		}

		// Column E: overdraft
		Cell R0170cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_overdraft() != null) {
				R0170cell4.setCellValue(record.getR0170_overdraft().doubleValue());
				R0170cell4.setCellStyle(numberStyle);
			} else {
				R0170cell4.setCellValue("");
				R0170cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0170cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_0_7days() != null) {
				R0170cell5.setCellValue(record.getR0170_0_7days().doubleValue());
				R0170cell5.setCellStyle(numberStyle);
			} else {
				R0170cell5.setCellValue("");
				R0170cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0170cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_8_14days() != null) {
				R0170cell6.setCellValue(record.getR0170_8_14days().doubleValue());
				R0170cell6.setCellStyle(numberStyle);
			} else {
				R0170cell6.setCellValue("");
				R0170cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0170cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_15days_1months() != null) {
				R0170cell7.setCellValue(record.getR0170_15days_1months().doubleValue());
				R0170cell7.setCellStyle(numberStyle);
			} else {
				R0170cell7.setCellValue("");
				R0170cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0170cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_1_2months() != null) {
				R0170cell8.setCellValue(record.getR0170_1_2months().doubleValue());
				R0170cell8.setCellStyle(numberStyle);
			} else {
				R0170cell8.setCellValue("");
				R0170cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0170cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_2_3months() != null) {
				R0170cell9.setCellValue(record.getR0170_2_3months().doubleValue());
				R0170cell9.setCellStyle(numberStyle);
			} else {
				R0170cell9.setCellValue("");
				R0170cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0170cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_3_6months() != null) {
				R0170cell10.setCellValue(record.getR0170_3_6months().doubleValue());
				R0170cell10.setCellStyle(numberStyle);
			} else {
				R0170cell10.setCellValue("");
				R0170cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0170cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_6_12months() != null) {
				R0170cell11.setCellValue(record.getR0170_6_12months().doubleValue());
				R0170cell11.setCellStyle(numberStyle);
			} else {
				R0170cell11.setCellValue("");
				R0170cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0170cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_1_2years() != null) {
				R0170cell12.setCellValue(record.getR0170_1_2years().doubleValue());
				R0170cell12.setCellStyle(numberStyle);
			} else {
				R0170cell12.setCellValue("");
				R0170cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0170cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_2_3years() != null) {
				R0170cell13.setCellValue(record.getR0170_2_3years().doubleValue());
				R0170cell13.setCellStyle(numberStyle);
			} else {
				R0170cell13.setCellValue("");
				R0170cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0170cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_3_4years() != null) {
				R0170cell14.setCellValue(record.getR0170_3_4years().doubleValue());
				R0170cell14.setCellStyle(numberStyle);
			} else {
				R0170cell14.setCellValue("");
				R0170cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0170cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_4_5years() != null) {
				R0170cell15.setCellValue(record.getR0170_4_5years().doubleValue());
				R0170cell15.setCellStyle(numberStyle);
			} else {
				R0170cell15.setCellValue("");
				R0170cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0170cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_5years() != null) {
				R0170cell16.setCellValue(record.getR0170_5years().doubleValue());
				R0170cell16.setCellStyle(numberStyle);
			} else {
				R0170cell16.setCellValue("");
				R0170cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0170cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0170cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0170_non_interest() != null) {
				R0170cell17.setCellValue(record.getR0170_non_interest().doubleValue());
				R0170cell17.setCellStyle(numberStyle);
			} else {
				R0170cell17.setCellValue("");
				R0170cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0180 - EXCEL ROW 27 ///////////
		row = sheet.getRow(26);
		if (row == null) {
			row = sheet.createRow(26);
		}

		// Column E: overdraft
		Cell R0180cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_overdraft() != null) {
				R0180cell4.setCellValue(record.getR0180_overdraft().doubleValue());
				R0180cell4.setCellStyle(numberStyle);
			} else {
				R0180cell4.setCellValue("");
				R0180cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0180cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_0_7days() != null) {
				R0180cell5.setCellValue(record.getR0180_0_7days().doubleValue());
				R0180cell5.setCellStyle(numberStyle);
			} else {
				R0180cell5.setCellValue("");
				R0180cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0180cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_8_14days() != null) {
				R0180cell6.setCellValue(record.getR0180_8_14days().doubleValue());
				R0180cell6.setCellStyle(numberStyle);
			} else {
				R0180cell6.setCellValue("");
				R0180cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0180cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_15days_1months() != null) {
				R0180cell7.setCellValue(record.getR0180_15days_1months().doubleValue());
				R0180cell7.setCellStyle(numberStyle);
			} else {
				R0180cell7.setCellValue("");
				R0180cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0180cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_1_2months() != null) {
				R0180cell8.setCellValue(record.getR0180_1_2months().doubleValue());
				R0180cell8.setCellStyle(numberStyle);
			} else {
				R0180cell8.setCellValue("");
				R0180cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0180cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_2_3months() != null) {
				R0180cell9.setCellValue(record.getR0180_2_3months().doubleValue());
				R0180cell9.setCellStyle(numberStyle);
			} else {
				R0180cell9.setCellValue("");
				R0180cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0180cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_3_6months() != null) {
				R0180cell10.setCellValue(record.getR0180_3_6months().doubleValue());
				R0180cell10.setCellStyle(numberStyle);
			} else {
				R0180cell10.setCellValue("");
				R0180cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0180cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_6_12months() != null) {
				R0180cell11.setCellValue(record.getR0180_6_12months().doubleValue());
				R0180cell11.setCellStyle(numberStyle);
			} else {
				R0180cell11.setCellValue("");
				R0180cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0180cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_1_2years() != null) {
				R0180cell12.setCellValue(record.getR0180_1_2years().doubleValue());
				R0180cell12.setCellStyle(numberStyle);
			} else {
				R0180cell12.setCellValue("");
				R0180cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0180cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_2_3years() != null) {
				R0180cell13.setCellValue(record.getR0180_2_3years().doubleValue());
				R0180cell13.setCellStyle(numberStyle);
			} else {
				R0180cell13.setCellValue("");
				R0180cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0180cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_3_4years() != null) {
				R0180cell14.setCellValue(record.getR0180_3_4years().doubleValue());
				R0180cell14.setCellStyle(numberStyle);
			} else {
				R0180cell14.setCellValue("");
				R0180cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0180cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_4_5years() != null) {
				R0180cell15.setCellValue(record.getR0180_4_5years().doubleValue());
				R0180cell15.setCellStyle(numberStyle);
			} else {
				R0180cell15.setCellValue("");
				R0180cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0180cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_5years() != null) {
				R0180cell16.setCellValue(record.getR0180_5years().doubleValue());
				R0180cell16.setCellStyle(numberStyle);
			} else {
				R0180cell16.setCellValue("");
				R0180cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0180cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0180cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0180_non_interest() != null) {
				R0180cell17.setCellValue(record.getR0180_non_interest().doubleValue());
				R0180cell17.setCellStyle(numberStyle);
			} else {
				R0180cell17.setCellValue("");
				R0180cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0190 - EXCEL ROW 28 ///////////
		row = sheet.getRow(27);
		if (row == null) {
			row = sheet.createRow(27);
		}

		// Column E: overdraft
		Cell R0190cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_overdraft() != null) {
				R0190cell4.setCellValue(record.getR0190_overdraft().doubleValue());
				R0190cell4.setCellStyle(numberStyle);
			} else {
				R0190cell4.setCellValue("");
				R0190cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0190cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_0_7days() != null) {
				R0190cell5.setCellValue(record.getR0190_0_7days().doubleValue());
				R0190cell5.setCellStyle(numberStyle);
			} else {
				R0190cell5.setCellValue("");
				R0190cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0190cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_8_14days() != null) {
				R0190cell6.setCellValue(record.getR0190_8_14days().doubleValue());
				R0190cell6.setCellStyle(numberStyle);
			} else {
				R0190cell6.setCellValue("");
				R0190cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0190cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_15days_1months() != null) {
				R0190cell7.setCellValue(record.getR0190_15days_1months().doubleValue());
				R0190cell7.setCellStyle(numberStyle);
			} else {
				R0190cell7.setCellValue("");
				R0190cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0190cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_1_2months() != null) {
				R0190cell8.setCellValue(record.getR0190_1_2months().doubleValue());
				R0190cell8.setCellStyle(numberStyle);
			} else {
				R0190cell8.setCellValue("");
				R0190cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0190cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_2_3months() != null) {
				R0190cell9.setCellValue(record.getR0190_2_3months().doubleValue());
				R0190cell9.setCellStyle(numberStyle);
			} else {
				R0190cell9.setCellValue("");
				R0190cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0190cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_3_6months() != null) {
				R0190cell10.setCellValue(record.getR0190_3_6months().doubleValue());
				R0190cell10.setCellStyle(numberStyle);
			} else {
				R0190cell10.setCellValue("");
				R0190cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0190cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_6_12months() != null) {
				R0190cell11.setCellValue(record.getR0190_6_12months().doubleValue());
				R0190cell11.setCellStyle(numberStyle);
			} else {
				R0190cell11.setCellValue("");
				R0190cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0190cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_1_2years() != null) {
				R0190cell12.setCellValue(record.getR0190_1_2years().doubleValue());
				R0190cell12.setCellStyle(numberStyle);
			} else {
				R0190cell12.setCellValue("");
				R0190cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0190cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_2_3years() != null) {
				R0190cell13.setCellValue(record.getR0190_2_3years().doubleValue());
				R0190cell13.setCellStyle(numberStyle);
			} else {
				R0190cell13.setCellValue("");
				R0190cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0190cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_3_4years() != null) {
				R0190cell14.setCellValue(record.getR0190_3_4years().doubleValue());
				R0190cell14.setCellStyle(numberStyle);
			} else {
				R0190cell14.setCellValue("");
				R0190cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0190cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_4_5years() != null) {
				R0190cell15.setCellValue(record.getR0190_4_5years().doubleValue());
				R0190cell15.setCellStyle(numberStyle);
			} else {
				R0190cell15.setCellValue("");
				R0190cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0190cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_5years() != null) {
				R0190cell16.setCellValue(record.getR0190_5years().doubleValue());
				R0190cell16.setCellStyle(numberStyle);
			} else {
				R0190cell16.setCellValue("");
				R0190cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0190cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0190cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0190_non_interest() != null) {
				R0190cell17.setCellValue(record.getR0190_non_interest().doubleValue());
				R0190cell17.setCellStyle(numberStyle);
			} else {
				R0190cell17.setCellValue("");
				R0190cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0200 - EXCEL ROW 29 ///////////
		row = sheet.getRow(28);
		if (row == null) {
			row = sheet.createRow(28);
		}

		// Column E: overdraft
		Cell R0200cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_overdraft() != null) {
				R0200cell4.setCellValue(record.getR0200_overdraft().doubleValue());
				R0200cell4.setCellStyle(numberStyle);
			} else {
				R0200cell4.setCellValue("");
				R0200cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0200cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_0_7days() != null) {
				R0200cell5.setCellValue(record.getR0200_0_7days().doubleValue());
				R0200cell5.setCellStyle(numberStyle);
			} else {
				R0200cell5.setCellValue("");
				R0200cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0200cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_8_14days() != null) {
				R0200cell6.setCellValue(record.getR0200_8_14days().doubleValue());
				R0200cell6.setCellStyle(numberStyle);
			} else {
				R0200cell6.setCellValue("");
				R0200cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0200cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_15days_1months() != null) {
				R0200cell7.setCellValue(record.getR0200_15days_1months().doubleValue());
				R0200cell7.setCellStyle(numberStyle);
			} else {
				R0200cell7.setCellValue("");
				R0200cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0200cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_1_2months() != null) {
				R0200cell8.setCellValue(record.getR0200_1_2months().doubleValue());
				R0200cell8.setCellStyle(numberStyle);
			} else {
				R0200cell8.setCellValue("");
				R0200cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0200cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_2_3months() != null) {
				R0200cell9.setCellValue(record.getR0200_2_3months().doubleValue());
				R0200cell9.setCellStyle(numberStyle);
			} else {
				R0200cell9.setCellValue("");
				R0200cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0200cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_3_6months() != null) {
				R0200cell10.setCellValue(record.getR0200_3_6months().doubleValue());
				R0200cell10.setCellStyle(numberStyle);
			} else {
				R0200cell10.setCellValue("");
				R0200cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0200cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_6_12months() != null) {
				R0200cell11.setCellValue(record.getR0200_6_12months().doubleValue());
				R0200cell11.setCellStyle(numberStyle);
			} else {
				R0200cell11.setCellValue("");
				R0200cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0200cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_1_2years() != null) {
				R0200cell12.setCellValue(record.getR0200_1_2years().doubleValue());
				R0200cell12.setCellStyle(numberStyle);
			} else {
				R0200cell12.setCellValue("");
				R0200cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0200cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_2_3years() != null) {
				R0200cell13.setCellValue(record.getR0200_2_3years().doubleValue());
				R0200cell13.setCellStyle(numberStyle);
			} else {
				R0200cell13.setCellValue("");
				R0200cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0200cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_3_4years() != null) {
				R0200cell14.setCellValue(record.getR0200_3_4years().doubleValue());
				R0200cell14.setCellStyle(numberStyle);
			} else {
				R0200cell14.setCellValue("");
				R0200cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0200cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_4_5years() != null) {
				R0200cell15.setCellValue(record.getR0200_4_5years().doubleValue());
				R0200cell15.setCellStyle(numberStyle);
			} else {
				R0200cell15.setCellValue("");
				R0200cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0200cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_5years() != null) {
				R0200cell16.setCellValue(record.getR0200_5years().doubleValue());
				R0200cell16.setCellStyle(numberStyle);
			} else {
				R0200cell16.setCellValue("");
				R0200cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0200cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0200cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0200_non_interest() != null) {
				R0200cell17.setCellValue(record.getR0200_non_interest().doubleValue());
				R0200cell17.setCellStyle(numberStyle);
			} else {
				R0200cell17.setCellValue("");
				R0200cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0210 - EXCEL ROW 30 ///////////
		row = sheet.getRow(29);
		if (row == null) {
			row = sheet.createRow(29);
		}

		// Column E: overdraft
		Cell R0210cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_overdraft() != null) {
				R0210cell4.setCellValue(record.getR0210_overdraft().doubleValue());
				R0210cell4.setCellStyle(numberStyle);
			} else {
				R0210cell4.setCellValue("");
				R0210cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0210cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_0_7days() != null) {
				R0210cell5.setCellValue(record.getR0210_0_7days().doubleValue());
				R0210cell5.setCellStyle(numberStyle);
			} else {
				R0210cell5.setCellValue("");
				R0210cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0210cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_8_14days() != null) {
				R0210cell6.setCellValue(record.getR0210_8_14days().doubleValue());
				R0210cell6.setCellStyle(numberStyle);
			} else {
				R0210cell6.setCellValue("");
				R0210cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0210cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_15days_1months() != null) {
				R0210cell7.setCellValue(record.getR0210_15days_1months().doubleValue());
				R0210cell7.setCellStyle(numberStyle);
			} else {
				R0210cell7.setCellValue("");
				R0210cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0210cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_1_2months() != null) {
				R0210cell8.setCellValue(record.getR0210_1_2months().doubleValue());
				R0210cell8.setCellStyle(numberStyle);
			} else {
				R0210cell8.setCellValue("");
				R0210cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0210cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_2_3months() != null) {
				R0210cell9.setCellValue(record.getR0210_2_3months().doubleValue());
				R0210cell9.setCellStyle(numberStyle);
			} else {
				R0210cell9.setCellValue("");
				R0210cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0210cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_3_6months() != null) {
				R0210cell10.setCellValue(record.getR0210_3_6months().doubleValue());
				R0210cell10.setCellStyle(numberStyle);
			} else {
				R0210cell10.setCellValue("");
				R0210cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0210cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_6_12months() != null) {
				R0210cell11.setCellValue(record.getR0210_6_12months().doubleValue());
				R0210cell11.setCellStyle(numberStyle);
			} else {
				R0210cell11.setCellValue("");
				R0210cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0210cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_1_2years() != null) {
				R0210cell12.setCellValue(record.getR0210_1_2years().doubleValue());
				R0210cell12.setCellStyle(numberStyle);
			} else {
				R0210cell12.setCellValue("");
				R0210cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0210cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_2_3years() != null) {
				R0210cell13.setCellValue(record.getR0210_2_3years().doubleValue());
				R0210cell13.setCellStyle(numberStyle);
			} else {
				R0210cell13.setCellValue("");
				R0210cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0210cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_3_4years() != null) {
				R0210cell14.setCellValue(record.getR0210_3_4years().doubleValue());
				R0210cell14.setCellStyle(numberStyle);
			} else {
				R0210cell14.setCellValue("");
				R0210cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0210cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_4_5years() != null) {
				R0210cell15.setCellValue(record.getR0210_4_5years().doubleValue());
				R0210cell15.setCellStyle(numberStyle);
			} else {
				R0210cell15.setCellValue("");
				R0210cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0210cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_5years() != null) {
				R0210cell16.setCellValue(record.getR0210_5years().doubleValue());
				R0210cell16.setCellStyle(numberStyle);
			} else {
				R0210cell16.setCellValue("");
				R0210cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0210cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0210cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0210_non_interest() != null) {
				R0210cell17.setCellValue(record.getR0210_non_interest().doubleValue());
				R0210cell17.setCellStyle(numberStyle);
			} else {
				R0210cell17.setCellValue("");
				R0210cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0220 - EXCEL ROW 31 ///////////
		row = sheet.getRow(30);
		if (row == null) {
			row = sheet.createRow(30);
		}

		// Column E: overdraft
		Cell R0220cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_overdraft() != null) {
				R0220cell4.setCellValue(record.getR0220_overdraft().doubleValue());
				R0220cell4.setCellStyle(numberStyle);
			} else {
				R0220cell4.setCellValue("");
				R0220cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0220cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_0_7days() != null) {
				R0220cell5.setCellValue(record.getR0220_0_7days().doubleValue());
				R0220cell5.setCellStyle(numberStyle);
			} else {
				R0220cell5.setCellValue("");
				R0220cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0220cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_8_14days() != null) {
				R0220cell6.setCellValue(record.getR0220_8_14days().doubleValue());
				R0220cell6.setCellStyle(numberStyle);
			} else {
				R0220cell6.setCellValue("");
				R0220cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0220cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_15days_1months() != null) {
				R0220cell7.setCellValue(record.getR0220_15days_1months().doubleValue());
				R0220cell7.setCellStyle(numberStyle);
			} else {
				R0220cell7.setCellValue("");
				R0220cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0220cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_1_2months() != null) {
				R0220cell8.setCellValue(record.getR0220_1_2months().doubleValue());
				R0220cell8.setCellStyle(numberStyle);
			} else {
				R0220cell8.setCellValue("");
				R0220cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0220cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_2_3months() != null) {
				R0220cell9.setCellValue(record.getR0220_2_3months().doubleValue());
				R0220cell9.setCellStyle(numberStyle);
			} else {
				R0220cell9.setCellValue("");
				R0220cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0220cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_3_6months() != null) {
				R0220cell10.setCellValue(record.getR0220_3_6months().doubleValue());
				R0220cell10.setCellStyle(numberStyle);
			} else {
				R0220cell10.setCellValue("");
				R0220cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0220cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_6_12months() != null) {
				R0220cell11.setCellValue(record.getR0220_6_12months().doubleValue());
				R0220cell11.setCellStyle(numberStyle);
			} else {
				R0220cell11.setCellValue("");
				R0220cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0220cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_1_2years() != null) {
				R0220cell12.setCellValue(record.getR0220_1_2years().doubleValue());
				R0220cell12.setCellStyle(numberStyle);
			} else {
				R0220cell12.setCellValue("");
				R0220cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0220cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_2_3years() != null) {
				R0220cell13.setCellValue(record.getR0220_2_3years().doubleValue());
				R0220cell13.setCellStyle(numberStyle);
			} else {
				R0220cell13.setCellValue("");
				R0220cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0220cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_3_4years() != null) {
				R0220cell14.setCellValue(record.getR0220_3_4years().doubleValue());
				R0220cell14.setCellStyle(numberStyle);
			} else {
				R0220cell14.setCellValue("");
				R0220cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0220cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_4_5years() != null) {
				R0220cell15.setCellValue(record.getR0220_4_5years().doubleValue());
				R0220cell15.setCellStyle(numberStyle);
			} else {
				R0220cell15.setCellValue("");
				R0220cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0220cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_5years() != null) {
				R0220cell16.setCellValue(record.getR0220_5years().doubleValue());
				R0220cell16.setCellStyle(numberStyle);
			} else {
				R0220cell16.setCellValue("");
				R0220cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0220cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0220cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0220_non_interest() != null) {
				R0220cell17.setCellValue(record.getR0220_non_interest().doubleValue());
				R0220cell17.setCellStyle(numberStyle);
			} else {
				R0220cell17.setCellValue("");
				R0220cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0230 - EXCEL ROW 32 ///////////
		row = sheet.getRow(31);
		if (row == null) {
			row = sheet.createRow(31);
		}

		// Column E: overdraft
		Cell R0230cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_overdraft() != null) {
				R0230cell4.setCellValue(record.getR0230_overdraft().doubleValue());
				R0230cell4.setCellStyle(numberStyle);
			} else {
				R0230cell4.setCellValue("");
				R0230cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0230cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_0_7days() != null) {
				R0230cell5.setCellValue(record.getR0230_0_7days().doubleValue());
				R0230cell5.setCellStyle(numberStyle);
			} else {
				R0230cell5.setCellValue("");
				R0230cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0230cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_8_14days() != null) {
				R0230cell6.setCellValue(record.getR0230_8_14days().doubleValue());
				R0230cell6.setCellStyle(numberStyle);
			} else {
				R0230cell6.setCellValue("");
				R0230cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0230cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_15days_1months() != null) {
				R0230cell7.setCellValue(record.getR0230_15days_1months().doubleValue());
				R0230cell7.setCellStyle(numberStyle);
			} else {
				R0230cell7.setCellValue("");
				R0230cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0230cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_1_2months() != null) {
				R0230cell8.setCellValue(record.getR0230_1_2months().doubleValue());
				R0230cell8.setCellStyle(numberStyle);
			} else {
				R0230cell8.setCellValue("");
				R0230cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0230cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_2_3months() != null) {
				R0230cell9.setCellValue(record.getR0230_2_3months().doubleValue());
				R0230cell9.setCellStyle(numberStyle);
			} else {
				R0230cell9.setCellValue("");
				R0230cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0230cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_3_6months() != null) {
				R0230cell10.setCellValue(record.getR0230_3_6months().doubleValue());
				R0230cell10.setCellStyle(numberStyle);
			} else {
				R0230cell10.setCellValue("");
				R0230cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0230cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_6_12months() != null) {
				R0230cell11.setCellValue(record.getR0230_6_12months().doubleValue());
				R0230cell11.setCellStyle(numberStyle);
			} else {
				R0230cell11.setCellValue("");
				R0230cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0230cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_1_2years() != null) {
				R0230cell12.setCellValue(record.getR0230_1_2years().doubleValue());
				R0230cell12.setCellStyle(numberStyle);
			} else {
				R0230cell12.setCellValue("");
				R0230cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0230cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_2_3years() != null) {
				R0230cell13.setCellValue(record.getR0230_2_3years().doubleValue());
				R0230cell13.setCellStyle(numberStyle);
			} else {
				R0230cell13.setCellValue("");
				R0230cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0230cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_3_4years() != null) {
				R0230cell14.setCellValue(record.getR0230_3_4years().doubleValue());
				R0230cell14.setCellStyle(numberStyle);
			} else {
				R0230cell14.setCellValue("");
				R0230cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0230cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_4_5years() != null) {
				R0230cell15.setCellValue(record.getR0230_4_5years().doubleValue());
				R0230cell15.setCellStyle(numberStyle);
			} else {
				R0230cell15.setCellValue("");
				R0230cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0230cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_5years() != null) {
				R0230cell16.setCellValue(record.getR0230_5years().doubleValue());
				R0230cell16.setCellStyle(numberStyle);
			} else {
				R0230cell16.setCellValue("");
				R0230cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0230cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0230cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0230_non_interest() != null) {
				R0230cell17.setCellValue(record.getR0230_non_interest().doubleValue());
				R0230cell17.setCellStyle(numberStyle);
			} else {
				R0230cell17.setCellValue("");
				R0230cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0240 - EXCEL ROW 33 ///////////
		row = sheet.getRow(32);
		if (row == null) {
			row = sheet.createRow(32);
		}

		// Column E: overdraft
		Cell R0240cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_overdraft() != null) {
				R0240cell4.setCellValue(record.getR0240_overdraft().doubleValue());
				R0240cell4.setCellStyle(numberStyle);
			} else {
				R0240cell4.setCellValue("");
				R0240cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0240cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_0_7days() != null) {
				R0240cell5.setCellValue(record.getR0240_0_7days().doubleValue());
				R0240cell5.setCellStyle(numberStyle);
			} else {
				R0240cell5.setCellValue("");
				R0240cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0240cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_8_14days() != null) {
				R0240cell6.setCellValue(record.getR0240_8_14days().doubleValue());
				R0240cell6.setCellStyle(numberStyle);
			} else {
				R0240cell6.setCellValue("");
				R0240cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0240cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_15days_1months() != null) {
				R0240cell7.setCellValue(record.getR0240_15days_1months().doubleValue());
				R0240cell7.setCellStyle(numberStyle);
			} else {
				R0240cell7.setCellValue("");
				R0240cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0240cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_1_2months() != null) {
				R0240cell8.setCellValue(record.getR0240_1_2months().doubleValue());
				R0240cell8.setCellStyle(numberStyle);
			} else {
				R0240cell8.setCellValue("");
				R0240cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0240cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_2_3months() != null) {
				R0240cell9.setCellValue(record.getR0240_2_3months().doubleValue());
				R0240cell9.setCellStyle(numberStyle);
			} else {
				R0240cell9.setCellValue("");
				R0240cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0240cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_3_6months() != null) {
				R0240cell10.setCellValue(record.getR0240_3_6months().doubleValue());
				R0240cell10.setCellStyle(numberStyle);
			} else {
				R0240cell10.setCellValue("");
				R0240cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0240cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_6_12months() != null) {
				R0240cell11.setCellValue(record.getR0240_6_12months().doubleValue());
				R0240cell11.setCellStyle(numberStyle);
			} else {
				R0240cell11.setCellValue("");
				R0240cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0240cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_1_2years() != null) {
				R0240cell12.setCellValue(record.getR0240_1_2years().doubleValue());
				R0240cell12.setCellStyle(numberStyle);
			} else {
				R0240cell12.setCellValue("");
				R0240cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0240cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_2_3years() != null) {
				R0240cell13.setCellValue(record.getR0240_2_3years().doubleValue());
				R0240cell13.setCellStyle(numberStyle);
			} else {
				R0240cell13.setCellValue("");
				R0240cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0240cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_3_4years() != null) {
				R0240cell14.setCellValue(record.getR0240_3_4years().doubleValue());
				R0240cell14.setCellStyle(numberStyle);
			} else {
				R0240cell14.setCellValue("");
				R0240cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0240cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_4_5years() != null) {
				R0240cell15.setCellValue(record.getR0240_4_5years().doubleValue());
				R0240cell15.setCellStyle(numberStyle);
			} else {
				R0240cell15.setCellValue("");
				R0240cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0240cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_5years() != null) {
				R0240cell16.setCellValue(record.getR0240_5years().doubleValue());
				R0240cell16.setCellStyle(numberStyle);
			} else {
				R0240cell16.setCellValue("");
				R0240cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0240cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0240cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0240_non_interest() != null) {
				R0240cell17.setCellValue(record.getR0240_non_interest().doubleValue());
				R0240cell17.setCellStyle(numberStyle);
			} else {
				R0240cell17.setCellValue("");
				R0240cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0250 - EXCEL ROW 34 ///////////
		row = sheet.getRow(33);
		if (row == null) {
			row = sheet.createRow(33);
		}

		// Column E: overdraft
		Cell R0250cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_overdraft() != null) {
				R0250cell4.setCellValue(record.getR0250_overdraft().doubleValue());
				R0250cell4.setCellStyle(numberStyle);
			} else {
				R0250cell4.setCellValue("");
				R0250cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0250cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_0_7days() != null) {
				R0250cell5.setCellValue(record.getR0250_0_7days().doubleValue());
				R0250cell5.setCellStyle(numberStyle);
			} else {
				R0250cell5.setCellValue("");
				R0250cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0250cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_8_14days() != null) {
				R0250cell6.setCellValue(record.getR0250_8_14days().doubleValue());
				R0250cell6.setCellStyle(numberStyle);
			} else {
				R0250cell6.setCellValue("");
				R0250cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0250cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_15days_1months() != null) {
				R0250cell7.setCellValue(record.getR0250_15days_1months().doubleValue());
				R0250cell7.setCellStyle(numberStyle);
			} else {
				R0250cell7.setCellValue("");
				R0250cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0250cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_1_2months() != null) {
				R0250cell8.setCellValue(record.getR0250_1_2months().doubleValue());
				R0250cell8.setCellStyle(numberStyle);
			} else {
				R0250cell8.setCellValue("");
				R0250cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0250cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_2_3months() != null) {
				R0250cell9.setCellValue(record.getR0250_2_3months().doubleValue());
				R0250cell9.setCellStyle(numberStyle);
			} else {
				R0250cell9.setCellValue("");
				R0250cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0250cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_3_6months() != null) {
				R0250cell10.setCellValue(record.getR0250_3_6months().doubleValue());
				R0250cell10.setCellStyle(numberStyle);
			} else {
				R0250cell10.setCellValue("");
				R0250cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0250cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_6_12months() != null) {
				R0250cell11.setCellValue(record.getR0250_6_12months().doubleValue());
				R0250cell11.setCellStyle(numberStyle);
			} else {
				R0250cell11.setCellValue("");
				R0250cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0250cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_1_2years() != null) {
				R0250cell12.setCellValue(record.getR0250_1_2years().doubleValue());
				R0250cell12.setCellStyle(numberStyle);
			} else {
				R0250cell12.setCellValue("");
				R0250cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0250cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_2_3years() != null) {
				R0250cell13.setCellValue(record.getR0250_2_3years().doubleValue());
				R0250cell13.setCellStyle(numberStyle);
			} else {
				R0250cell13.setCellValue("");
				R0250cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0250cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_3_4years() != null) {
				R0250cell14.setCellValue(record.getR0250_3_4years().doubleValue());
				R0250cell14.setCellStyle(numberStyle);
			} else {
				R0250cell14.setCellValue("");
				R0250cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0250cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_4_5years() != null) {
				R0250cell15.setCellValue(record.getR0250_4_5years().doubleValue());
				R0250cell15.setCellStyle(numberStyle);
			} else {
				R0250cell15.setCellValue("");
				R0250cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0250cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_5years() != null) {
				R0250cell16.setCellValue(record.getR0250_5years().doubleValue());
				R0250cell16.setCellStyle(numberStyle);
			} else {
				R0250cell16.setCellValue("");
				R0250cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0250cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0250cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0250_non_interest() != null) {
				R0250cell17.setCellValue(record.getR0250_non_interest().doubleValue());
				R0250cell17.setCellStyle(numberStyle);
			} else {
				R0250cell17.setCellValue("");
				R0250cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0260 - EXCEL ROW 35 ///////////
		row = sheet.getRow(34);
		if (row == null) {
			row = sheet.createRow(34);
		}

		// Column E: overdraft
		Cell R0260cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_overdraft() != null) {
				R0260cell4.setCellValue(record.getR0260_overdraft().doubleValue());
				R0260cell4.setCellStyle(numberStyle);
			} else {
				R0260cell4.setCellValue("");
				R0260cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0260cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_0_7days() != null) {
				R0260cell5.setCellValue(record.getR0260_0_7days().doubleValue());
				R0260cell5.setCellStyle(numberStyle);
			} else {
				R0260cell5.setCellValue("");
				R0260cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0260cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_8_14days() != null) {
				R0260cell6.setCellValue(record.getR0260_8_14days().doubleValue());
				R0260cell6.setCellStyle(numberStyle);
			} else {
				R0260cell6.setCellValue("");
				R0260cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0260cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_15days_1months() != null) {
				R0260cell7.setCellValue(record.getR0260_15days_1months().doubleValue());
				R0260cell7.setCellStyle(numberStyle);
			} else {
				R0260cell7.setCellValue("");
				R0260cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0260cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_1_2months() != null) {
				R0260cell8.setCellValue(record.getR0260_1_2months().doubleValue());
				R0260cell8.setCellStyle(numberStyle);
			} else {
				R0260cell8.setCellValue("");
				R0260cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0260cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_2_3months() != null) {
				R0260cell9.setCellValue(record.getR0260_2_3months().doubleValue());
				R0260cell9.setCellStyle(numberStyle);
			} else {
				R0260cell9.setCellValue("");
				R0260cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0260cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_3_6months() != null) {
				R0260cell10.setCellValue(record.getR0260_3_6months().doubleValue());
				R0260cell10.setCellStyle(numberStyle);
			} else {
				R0260cell10.setCellValue("");
				R0260cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0260cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_6_12months() != null) {
				R0260cell11.setCellValue(record.getR0260_6_12months().doubleValue());
				R0260cell11.setCellStyle(numberStyle);
			} else {
				R0260cell11.setCellValue("");
				R0260cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0260cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_1_2years() != null) {
				R0260cell12.setCellValue(record.getR0260_1_2years().doubleValue());
				R0260cell12.setCellStyle(numberStyle);
			} else {
				R0260cell12.setCellValue("");
				R0260cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0260cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_2_3years() != null) {
				R0260cell13.setCellValue(record.getR0260_2_3years().doubleValue());
				R0260cell13.setCellStyle(numberStyle);
			} else {
				R0260cell13.setCellValue("");
				R0260cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0260cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_3_4years() != null) {
				R0260cell14.setCellValue(record.getR0260_3_4years().doubleValue());
				R0260cell14.setCellStyle(numberStyle);
			} else {
				R0260cell14.setCellValue("");
				R0260cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0260cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_4_5years() != null) {
				R0260cell15.setCellValue(record.getR0260_4_5years().doubleValue());
				R0260cell15.setCellStyle(numberStyle);
			} else {
				R0260cell15.setCellValue("");
				R0260cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0260cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_5years() != null) {
				R0260cell16.setCellValue(record.getR0260_5years().doubleValue());
				R0260cell16.setCellStyle(numberStyle);
			} else {
				R0260cell16.setCellValue("");
				R0260cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0260cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0260cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0260_non_interest() != null) {
				R0260cell17.setCellValue(record.getR0260_non_interest().doubleValue());
				R0260cell17.setCellStyle(numberStyle);
			} else {
				R0260cell17.setCellValue("");
				R0260cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0270 - EXCEL ROW 36 ///////////
		row = sheet.getRow(35);
		if (row == null) {
			row = sheet.createRow(35);
		}

		// Column E: overdraft
		Cell R0270cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_overdraft() != null) {
				R0270cell4.setCellValue(record.getR0270_overdraft().doubleValue());
				R0270cell4.setCellStyle(numberStyle);
			} else {
				R0270cell4.setCellValue("");
				R0270cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0270cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_0_7days() != null) {
				R0270cell5.setCellValue(record.getR0270_0_7days().doubleValue());
				R0270cell5.setCellStyle(numberStyle);
			} else {
				R0270cell5.setCellValue("");
				R0270cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0270cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_8_14days() != null) {
				R0270cell6.setCellValue(record.getR0270_8_14days().doubleValue());
				R0270cell6.setCellStyle(numberStyle);
			} else {
				R0270cell6.setCellValue("");
				R0270cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0270cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_15days_1months() != null) {
				R0270cell7.setCellValue(record.getR0270_15days_1months().doubleValue());
				R0270cell7.setCellStyle(numberStyle);
			} else {
				R0270cell7.setCellValue("");
				R0270cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0270cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_1_2months() != null) {
				R0270cell8.setCellValue(record.getR0270_1_2months().doubleValue());
				R0270cell8.setCellStyle(numberStyle);
			} else {
				R0270cell8.setCellValue("");
				R0270cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0270cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_2_3months() != null) {
				R0270cell9.setCellValue(record.getR0270_2_3months().doubleValue());
				R0270cell9.setCellStyle(numberStyle);
			} else {
				R0270cell9.setCellValue("");
				R0270cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0270cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_3_6months() != null) {
				R0270cell10.setCellValue(record.getR0270_3_6months().doubleValue());
				R0270cell10.setCellStyle(numberStyle);
			} else {
				R0270cell10.setCellValue("");
				R0270cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0270cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_6_12months() != null) {
				R0270cell11.setCellValue(record.getR0270_6_12months().doubleValue());
				R0270cell11.setCellStyle(numberStyle);
			} else {
				R0270cell11.setCellValue("");
				R0270cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0270cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_1_2years() != null) {
				R0270cell12.setCellValue(record.getR0270_1_2years().doubleValue());
				R0270cell12.setCellStyle(numberStyle);
			} else {
				R0270cell12.setCellValue("");
				R0270cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0270cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_2_3years() != null) {
				R0270cell13.setCellValue(record.getR0270_2_3years().doubleValue());
				R0270cell13.setCellStyle(numberStyle);
			} else {
				R0270cell13.setCellValue("");
				R0270cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0270cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_3_4years() != null) {
				R0270cell14.setCellValue(record.getR0270_3_4years().doubleValue());
				R0270cell14.setCellStyle(numberStyle);
			} else {
				R0270cell14.setCellValue("");
				R0270cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0270cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_4_5years() != null) {
				R0270cell15.setCellValue(record.getR0270_4_5years().doubleValue());
				R0270cell15.setCellStyle(numberStyle);
			} else {
				R0270cell15.setCellValue("");
				R0270cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0270cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_5years() != null) {
				R0270cell16.setCellValue(record.getR0270_5years().doubleValue());
				R0270cell16.setCellStyle(numberStyle);
			} else {
				R0270cell16.setCellValue("");
				R0270cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0270cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0270cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0270_non_interest() != null) {
				R0270cell17.setCellValue(record.getR0270_non_interest().doubleValue());
				R0270cell17.setCellStyle(numberStyle);
			} else {
				R0270cell17.setCellValue("");
				R0270cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0280 - EXCEL ROW 37 ///////////
		row = sheet.getRow(36);
		if (row == null) {
			row = sheet.createRow(36);
		}

		// Column E: overdraft
		Cell R0280cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_overdraft() != null) {
				R0280cell4.setCellValue(record.getR0280_overdraft().doubleValue());
				R0280cell4.setCellStyle(numberStyle);
			} else {
				R0280cell4.setCellValue("");
				R0280cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0280cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_0_7days() != null) {
				R0280cell5.setCellValue(record.getR0280_0_7days().doubleValue());
				R0280cell5.setCellStyle(numberStyle);
			} else {
				R0280cell5.setCellValue("");
				R0280cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0280cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_8_14days() != null) {
				R0280cell6.setCellValue(record.getR0280_8_14days().doubleValue());
				R0280cell6.setCellStyle(numberStyle);
			} else {
				R0280cell6.setCellValue("");
				R0280cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0280cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_15days_1months() != null) {
				R0280cell7.setCellValue(record.getR0280_15days_1months().doubleValue());
				R0280cell7.setCellStyle(numberStyle);
			} else {
				R0280cell7.setCellValue("");
				R0280cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0280cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_1_2months() != null) {
				R0280cell8.setCellValue(record.getR0280_1_2months().doubleValue());
				R0280cell8.setCellStyle(numberStyle);
			} else {
				R0280cell8.setCellValue("");
				R0280cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0280cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_2_3months() != null) {
				R0280cell9.setCellValue(record.getR0280_2_3months().doubleValue());
				R0280cell9.setCellStyle(numberStyle);
			} else {
				R0280cell9.setCellValue("");
				R0280cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0280cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_3_6months() != null) {
				R0280cell10.setCellValue(record.getR0280_3_6months().doubleValue());
				R0280cell10.setCellStyle(numberStyle);
			} else {
				R0280cell10.setCellValue("");
				R0280cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0280cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_6_12months() != null) {
				R0280cell11.setCellValue(record.getR0280_6_12months().doubleValue());
				R0280cell11.setCellStyle(numberStyle);
			} else {
				R0280cell11.setCellValue("");
				R0280cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0280cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_1_2years() != null) {
				R0280cell12.setCellValue(record.getR0280_1_2years().doubleValue());
				R0280cell12.setCellStyle(numberStyle);
			} else {
				R0280cell12.setCellValue("");
				R0280cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0280cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_2_3years() != null) {
				R0280cell13.setCellValue(record.getR0280_2_3years().doubleValue());
				R0280cell13.setCellStyle(numberStyle);
			} else {
				R0280cell13.setCellValue("");
				R0280cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0280cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_3_4years() != null) {
				R0280cell14.setCellValue(record.getR0280_3_4years().doubleValue());
				R0280cell14.setCellStyle(numberStyle);
			} else {
				R0280cell14.setCellValue("");
				R0280cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0280cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_4_5years() != null) {
				R0280cell15.setCellValue(record.getR0280_4_5years().doubleValue());
				R0280cell15.setCellStyle(numberStyle);
			} else {
				R0280cell15.setCellValue("");
				R0280cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0280cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_5years() != null) {
				R0280cell16.setCellValue(record.getR0280_5years().doubleValue());
				R0280cell16.setCellStyle(numberStyle);
			} else {
				R0280cell16.setCellValue("");
				R0280cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0280cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0280cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0280_non_interest() != null) {
				R0280cell17.setCellValue(record.getR0280_non_interest().doubleValue());
				R0280cell17.setCellStyle(numberStyle);
			} else {
				R0280cell17.setCellValue("");
				R0280cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0290 - EXCEL ROW 38 ///////////
		row = sheet.getRow(37);
		if (row == null) {
			row = sheet.createRow(37);
		}

		// Column E: overdraft
		Cell R0290cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_overdraft() != null) {
				R0290cell4.setCellValue(record.getR0290_overdraft().doubleValue());
				R0290cell4.setCellStyle(numberStyle);
			} else {
				R0290cell4.setCellValue("");
				R0290cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0290cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_0_7days() != null) {
				R0290cell5.setCellValue(record.getR0290_0_7days().doubleValue());
				R0290cell5.setCellStyle(numberStyle);
			} else {
				R0290cell5.setCellValue("");
				R0290cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0290cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_8_14days() != null) {
				R0290cell6.setCellValue(record.getR0290_8_14days().doubleValue());
				R0290cell6.setCellStyle(numberStyle);
			} else {
				R0290cell6.setCellValue("");
				R0290cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0290cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_15days_1months() != null) {
				R0290cell7.setCellValue(record.getR0290_15days_1months().doubleValue());
				R0290cell7.setCellStyle(numberStyle);
			} else {
				R0290cell7.setCellValue("");
				R0290cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0290cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_1_2months() != null) {
				R0290cell8.setCellValue(record.getR0290_1_2months().doubleValue());
				R0290cell8.setCellStyle(numberStyle);
			} else {
				R0290cell8.setCellValue("");
				R0290cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0290cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_2_3months() != null) {
				R0290cell9.setCellValue(record.getR0290_2_3months().doubleValue());
				R0290cell9.setCellStyle(numberStyle);
			} else {
				R0290cell9.setCellValue("");
				R0290cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0290cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_3_6months() != null) {
				R0290cell10.setCellValue(record.getR0290_3_6months().doubleValue());
				R0290cell10.setCellStyle(numberStyle);
			} else {
				R0290cell10.setCellValue("");
				R0290cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0290cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_6_12months() != null) {
				R0290cell11.setCellValue(record.getR0290_6_12months().doubleValue());
				R0290cell11.setCellStyle(numberStyle);
			} else {
				R0290cell11.setCellValue("");
				R0290cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0290cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_1_2years() != null) {
				R0290cell12.setCellValue(record.getR0290_1_2years().doubleValue());
				R0290cell12.setCellStyle(numberStyle);
			} else {
				R0290cell12.setCellValue("");
				R0290cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0290cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_2_3years() != null) {
				R0290cell13.setCellValue(record.getR0290_2_3years().doubleValue());
				R0290cell13.setCellStyle(numberStyle);
			} else {
				R0290cell13.setCellValue("");
				R0290cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0290cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_3_4years() != null) {
				R0290cell14.setCellValue(record.getR0290_3_4years().doubleValue());
				R0290cell14.setCellStyle(numberStyle);
			} else {
				R0290cell14.setCellValue("");
				R0290cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0290cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_4_5years() != null) {
				R0290cell15.setCellValue(record.getR0290_4_5years().doubleValue());
				R0290cell15.setCellStyle(numberStyle);
			} else {
				R0290cell15.setCellValue("");
				R0290cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0290cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_5years() != null) {
				R0290cell16.setCellValue(record.getR0290_5years().doubleValue());
				R0290cell16.setCellStyle(numberStyle);
			} else {
				R0290cell16.setCellValue("");
				R0290cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0290cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0290cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0290_non_interest() != null) {
				R0290cell17.setCellValue(record.getR0290_non_interest().doubleValue());
				R0290cell17.setCellStyle(numberStyle);
			} else {
				R0290cell17.setCellValue("");
				R0290cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0300 - EXCEL ROW 39 ///////////
		row = sheet.getRow(38);
		if (row == null) {
			row = sheet.createRow(38);
		}

		// Column E: overdraft
		Cell R0300cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_overdraft() != null) {
				R0300cell4.setCellValue(record.getR0300_overdraft().doubleValue());
				R0300cell4.setCellStyle(numberStyle);
			} else {
				R0300cell4.setCellValue("");
				R0300cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0300cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_0_7days() != null) {
				R0300cell5.setCellValue(record.getR0300_0_7days().doubleValue());
				R0300cell5.setCellStyle(numberStyle);
			} else {
				R0300cell5.setCellValue("");
				R0300cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0300cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_8_14days() != null) {
				R0300cell6.setCellValue(record.getR0300_8_14days().doubleValue());
				R0300cell6.setCellStyle(numberStyle);
			} else {
				R0300cell6.setCellValue("");
				R0300cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0300cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_15days_1months() != null) {
				R0300cell7.setCellValue(record.getR0300_15days_1months().doubleValue());
				R0300cell7.setCellStyle(numberStyle);
			} else {
				R0300cell7.setCellValue("");
				R0300cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0300cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_1_2months() != null) {
				R0300cell8.setCellValue(record.getR0300_1_2months().doubleValue());
				R0300cell8.setCellStyle(numberStyle);
			} else {
				R0300cell8.setCellValue("");
				R0300cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0300cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_2_3months() != null) {
				R0300cell9.setCellValue(record.getR0300_2_3months().doubleValue());
				R0300cell9.setCellStyle(numberStyle);
			} else {
				R0300cell9.setCellValue("");
				R0300cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0300cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_3_6months() != null) {
				R0300cell10.setCellValue(record.getR0300_3_6months().doubleValue());
				R0300cell10.setCellStyle(numberStyle);
			} else {
				R0300cell10.setCellValue("");
				R0300cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0300cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_6_12months() != null) {
				R0300cell11.setCellValue(record.getR0300_6_12months().doubleValue());
				R0300cell11.setCellStyle(numberStyle);
			} else {
				R0300cell11.setCellValue("");
				R0300cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0300cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_1_2years() != null) {
				R0300cell12.setCellValue(record.getR0300_1_2years().doubleValue());
				R0300cell12.setCellStyle(numberStyle);
			} else {
				R0300cell12.setCellValue("");
				R0300cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0300cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_2_3years() != null) {
				R0300cell13.setCellValue(record.getR0300_2_3years().doubleValue());
				R0300cell13.setCellStyle(numberStyle);
			} else {
				R0300cell13.setCellValue("");
				R0300cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0300cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_3_4years() != null) {
				R0300cell14.setCellValue(record.getR0300_3_4years().doubleValue());
				R0300cell14.setCellStyle(numberStyle);
			} else {
				R0300cell14.setCellValue("");
				R0300cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0300cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_4_5years() != null) {
				R0300cell15.setCellValue(record.getR0300_4_5years().doubleValue());
				R0300cell15.setCellStyle(numberStyle);
			} else {
				R0300cell15.setCellValue("");
				R0300cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0300cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_5years() != null) {
				R0300cell16.setCellValue(record.getR0300_5years().doubleValue());
				R0300cell16.setCellStyle(numberStyle);
			} else {
				R0300cell16.setCellValue("");
				R0300cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0300cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0300cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0300_non_interest() != null) {
				R0300cell17.setCellValue(record.getR0300_non_interest().doubleValue());
				R0300cell17.setCellStyle(numberStyle);
			} else {
				R0300cell17.setCellValue("");
				R0300cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0310 - EXCEL ROW 40 ///////////
		row = sheet.getRow(39);
		if (row == null) {
			row = sheet.createRow(39);
		}

		// Column E: overdraft
		Cell R0310cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_overdraft() != null) {
				R0310cell4.setCellValue(record.getR0310_overdraft().doubleValue());
				R0310cell4.setCellStyle(numberStyle);
			} else {
				R0310cell4.setCellValue("");
				R0310cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0310cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_0_7days() != null) {
				R0310cell5.setCellValue(record.getR0310_0_7days().doubleValue());
				R0310cell5.setCellStyle(numberStyle);
			} else {
				R0310cell5.setCellValue("");
				R0310cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0310cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_8_14days() != null) {
				R0310cell6.setCellValue(record.getR0310_8_14days().doubleValue());
				R0310cell6.setCellStyle(numberStyle);
			} else {
				R0310cell6.setCellValue("");
				R0310cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0310cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_15days_1months() != null) {
				R0310cell7.setCellValue(record.getR0310_15days_1months().doubleValue());
				R0310cell7.setCellStyle(numberStyle);
			} else {
				R0310cell7.setCellValue("");
				R0310cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0310cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_1_2months() != null) {
				R0310cell8.setCellValue(record.getR0310_1_2months().doubleValue());
				R0310cell8.setCellStyle(numberStyle);
			} else {
				R0310cell8.setCellValue("");
				R0310cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0310cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_2_3months() != null) {
				R0310cell9.setCellValue(record.getR0310_2_3months().doubleValue());
				R0310cell9.setCellStyle(numberStyle);
			} else {
				R0310cell9.setCellValue("");
				R0310cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0310cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_3_6months() != null) {
				R0310cell10.setCellValue(record.getR0310_3_6months().doubleValue());
				R0310cell10.setCellStyle(numberStyle);
			} else {
				R0310cell10.setCellValue("");
				R0310cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0310cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_6_12months() != null) {
				R0310cell11.setCellValue(record.getR0310_6_12months().doubleValue());
				R0310cell11.setCellStyle(numberStyle);
			} else {
				R0310cell11.setCellValue("");
				R0310cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0310cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_1_2years() != null) {
				R0310cell12.setCellValue(record.getR0310_1_2years().doubleValue());
				R0310cell12.setCellStyle(numberStyle);
			} else {
				R0310cell12.setCellValue("");
				R0310cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0310cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_2_3years() != null) {
				R0310cell13.setCellValue(record.getR0310_2_3years().doubleValue());
				R0310cell13.setCellStyle(numberStyle);
			} else {
				R0310cell13.setCellValue("");
				R0310cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0310cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_3_4years() != null) {
				R0310cell14.setCellValue(record.getR0310_3_4years().doubleValue());
				R0310cell14.setCellStyle(numberStyle);
			} else {
				R0310cell14.setCellValue("");
				R0310cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0310cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_4_5years() != null) {
				R0310cell15.setCellValue(record.getR0310_4_5years().doubleValue());
				R0310cell15.setCellStyle(numberStyle);
			} else {
				R0310cell15.setCellValue("");
				R0310cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0310cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_5years() != null) {
				R0310cell16.setCellValue(record.getR0310_5years().doubleValue());
				R0310cell16.setCellStyle(numberStyle);
			} else {
				R0310cell16.setCellValue("");
				R0310cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0310cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0310cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0310_non_interest() != null) {
				R0310cell17.setCellValue(record.getR0310_non_interest().doubleValue());
				R0310cell17.setCellStyle(numberStyle);
			} else {
				R0310cell17.setCellValue("");
				R0310cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0320 - EXCEL ROW 41 ///////////
		row = sheet.getRow(40);
		if (row == null) {
			row = sheet.createRow(40);
		}

		// Column E: overdraft
		Cell R0320cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_overdraft() != null) {
				R0320cell4.setCellValue(record.getR0320_overdraft().doubleValue());
				R0320cell4.setCellStyle(numberStyle);
			} else {
				R0320cell4.setCellValue("");
				R0320cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0320cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_0_7days() != null) {
				R0320cell5.setCellValue(record.getR0320_0_7days().doubleValue());
				R0320cell5.setCellStyle(numberStyle);
			} else {
				R0320cell5.setCellValue("");
				R0320cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0320cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_8_14days() != null) {
				R0320cell6.setCellValue(record.getR0320_8_14days().doubleValue());
				R0320cell6.setCellStyle(numberStyle);
			} else {
				R0320cell6.setCellValue("");
				R0320cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0320cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_15days_1months() != null) {
				R0320cell7.setCellValue(record.getR0320_15days_1months().doubleValue());
				R0320cell7.setCellStyle(numberStyle);
			} else {
				R0320cell7.setCellValue("");
				R0320cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0320cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_1_2months() != null) {
				R0320cell8.setCellValue(record.getR0320_1_2months().doubleValue());
				R0320cell8.setCellStyle(numberStyle);
			} else {
				R0320cell8.setCellValue("");
				R0320cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0320cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_2_3months() != null) {
				R0320cell9.setCellValue(record.getR0320_2_3months().doubleValue());
				R0320cell9.setCellStyle(numberStyle);
			} else {
				R0320cell9.setCellValue("");
				R0320cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0320cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_3_6months() != null) {
				R0320cell10.setCellValue(record.getR0320_3_6months().doubleValue());
				R0320cell10.setCellStyle(numberStyle);
			} else {
				R0320cell10.setCellValue("");
				R0320cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0320cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_6_12months() != null) {
				R0320cell11.setCellValue(record.getR0320_6_12months().doubleValue());
				R0320cell11.setCellStyle(numberStyle);
			} else {
				R0320cell11.setCellValue("");
				R0320cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0320cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_1_2years() != null) {
				R0320cell12.setCellValue(record.getR0320_1_2years().doubleValue());
				R0320cell12.setCellStyle(numberStyle);
			} else {
				R0320cell12.setCellValue("");
				R0320cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0320cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_2_3years() != null) {
				R0320cell13.setCellValue(record.getR0320_2_3years().doubleValue());
				R0320cell13.setCellStyle(numberStyle);
			} else {
				R0320cell13.setCellValue("");
				R0320cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0320cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_3_4years() != null) {
				R0320cell14.setCellValue(record.getR0320_3_4years().doubleValue());
				R0320cell14.setCellStyle(numberStyle);
			} else {
				R0320cell14.setCellValue("");
				R0320cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0320cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_4_5years() != null) {
				R0320cell15.setCellValue(record.getR0320_4_5years().doubleValue());
				R0320cell15.setCellStyle(numberStyle);
			} else {
				R0320cell15.setCellValue("");
				R0320cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0320cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_5years() != null) {
				R0320cell16.setCellValue(record.getR0320_5years().doubleValue());
				R0320cell16.setCellStyle(numberStyle);
			} else {
				R0320cell16.setCellValue("");
				R0320cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0320cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0320cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0320_non_interest() != null) {
				R0320cell17.setCellValue(record.getR0320_non_interest().doubleValue());
				R0320cell17.setCellStyle(numberStyle);
			} else {
				R0320cell17.setCellValue("");
				R0320cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0330 - EXCEL ROW 42 ///////////
		row = sheet.getRow(41);
		if (row == null) {
			row = sheet.createRow(41);
		}

		// Column E: overdraft
		Cell R0330cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_overdraft() != null) {
				R0330cell4.setCellValue(record.getR0330_overdraft().doubleValue());
				R0330cell4.setCellStyle(numberStyle);
			} else {
				R0330cell4.setCellValue("");
				R0330cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0330cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_0_7days() != null) {
				R0330cell5.setCellValue(record.getR0330_0_7days().doubleValue());
				R0330cell5.setCellStyle(numberStyle);
			} else {
				R0330cell5.setCellValue("");
				R0330cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0330cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_8_14days() != null) {
				R0330cell6.setCellValue(record.getR0330_8_14days().doubleValue());
				R0330cell6.setCellStyle(numberStyle);
			} else {
				R0330cell6.setCellValue("");
				R0330cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0330cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_15days_1months() != null) {
				R0330cell7.setCellValue(record.getR0330_15days_1months().doubleValue());
				R0330cell7.setCellStyle(numberStyle);
			} else {
				R0330cell7.setCellValue("");
				R0330cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0330cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_1_2months() != null) {
				R0330cell8.setCellValue(record.getR0330_1_2months().doubleValue());
				R0330cell8.setCellStyle(numberStyle);
			} else {
				R0330cell8.setCellValue("");
				R0330cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0330cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_2_3months() != null) {
				R0330cell9.setCellValue(record.getR0330_2_3months().doubleValue());
				R0330cell9.setCellStyle(numberStyle);
			} else {
				R0330cell9.setCellValue("");
				R0330cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0330cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_3_6months() != null) {
				R0330cell10.setCellValue(record.getR0330_3_6months().doubleValue());
				R0330cell10.setCellStyle(numberStyle);
			} else {
				R0330cell10.setCellValue("");
				R0330cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0330cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_6_12months() != null) {
				R0330cell11.setCellValue(record.getR0330_6_12months().doubleValue());
				R0330cell11.setCellStyle(numberStyle);
			} else {
				R0330cell11.setCellValue("");
				R0330cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0330cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_1_2years() != null) {
				R0330cell12.setCellValue(record.getR0330_1_2years().doubleValue());
				R0330cell12.setCellStyle(numberStyle);
			} else {
				R0330cell12.setCellValue("");
				R0330cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0330cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_2_3years() != null) {
				R0330cell13.setCellValue(record.getR0330_2_3years().doubleValue());
				R0330cell13.setCellStyle(numberStyle);
			} else {
				R0330cell13.setCellValue("");
				R0330cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0330cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_3_4years() != null) {
				R0330cell14.setCellValue(record.getR0330_3_4years().doubleValue());
				R0330cell14.setCellStyle(numberStyle);
			} else {
				R0330cell14.setCellValue("");
				R0330cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0330cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_4_5years() != null) {
				R0330cell15.setCellValue(record.getR0330_4_5years().doubleValue());
				R0330cell15.setCellStyle(numberStyle);
			} else {
				R0330cell15.setCellValue("");
				R0330cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0330cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_5years() != null) {
				R0330cell16.setCellValue(record.getR0330_5years().doubleValue());
				R0330cell16.setCellStyle(numberStyle);
			} else {
				R0330cell16.setCellValue("");
				R0330cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0330cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0330cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0330_non_interest() != null) {
				R0330cell17.setCellValue(record.getR0330_non_interest().doubleValue());
				R0330cell17.setCellStyle(numberStyle);
			} else {
				R0330cell17.setCellValue("");
				R0330cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0340 - EXCEL ROW 43 ///////////
		row = sheet.getRow(42);
		if (row == null) {
			row = sheet.createRow(42);
		}

		// Column E: overdraft
		Cell R0340cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_overdraft() != null) {
				R0340cell4.setCellValue(record.getR0340_overdraft().doubleValue());
				R0340cell4.setCellStyle(numberStyle);
			} else {
				R0340cell4.setCellValue("");
				R0340cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0340cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_0_7days() != null) {
				R0340cell5.setCellValue(record.getR0340_0_7days().doubleValue());
				R0340cell5.setCellStyle(numberStyle);
			} else {
				R0340cell5.setCellValue("");
				R0340cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0340cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_8_14days() != null) {
				R0340cell6.setCellValue(record.getR0340_8_14days().doubleValue());
				R0340cell6.setCellStyle(numberStyle);
			} else {
				R0340cell6.setCellValue("");
				R0340cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0340cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_15days_1months() != null) {
				R0340cell7.setCellValue(record.getR0340_15days_1months().doubleValue());
				R0340cell7.setCellStyle(numberStyle);
			} else {
				R0340cell7.setCellValue("");
				R0340cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0340cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_1_2months() != null) {
				R0340cell8.setCellValue(record.getR0340_1_2months().doubleValue());
				R0340cell8.setCellStyle(numberStyle);
			} else {
				R0340cell8.setCellValue("");
				R0340cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0340cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_2_3months() != null) {
				R0340cell9.setCellValue(record.getR0340_2_3months().doubleValue());
				R0340cell9.setCellStyle(numberStyle);
			} else {
				R0340cell9.setCellValue("");
				R0340cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0340cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_3_6months() != null) {
				R0340cell10.setCellValue(record.getR0340_3_6months().doubleValue());
				R0340cell10.setCellStyle(numberStyle);
			} else {
				R0340cell10.setCellValue("");
				R0340cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0340cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_6_12months() != null) {
				R0340cell11.setCellValue(record.getR0340_6_12months().doubleValue());
				R0340cell11.setCellStyle(numberStyle);
			} else {
				R0340cell11.setCellValue("");
				R0340cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0340cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_1_2years() != null) {
				R0340cell12.setCellValue(record.getR0340_1_2years().doubleValue());
				R0340cell12.setCellStyle(numberStyle);
			} else {
				R0340cell12.setCellValue("");
				R0340cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0340cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_2_3years() != null) {
				R0340cell13.setCellValue(record.getR0340_2_3years().doubleValue());
				R0340cell13.setCellStyle(numberStyle);
			} else {
				R0340cell13.setCellValue("");
				R0340cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0340cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_3_4years() != null) {
				R0340cell14.setCellValue(record.getR0340_3_4years().doubleValue());
				R0340cell14.setCellStyle(numberStyle);
			} else {
				R0340cell14.setCellValue("");
				R0340cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0340cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_4_5years() != null) {
				R0340cell15.setCellValue(record.getR0340_4_5years().doubleValue());
				R0340cell15.setCellStyle(numberStyle);
			} else {
				R0340cell15.setCellValue("");
				R0340cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0340cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_5years() != null) {
				R0340cell16.setCellValue(record.getR0340_5years().doubleValue());
				R0340cell16.setCellStyle(numberStyle);
			} else {
				R0340cell16.setCellValue("");
				R0340cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0340cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0340cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0340_non_interest() != null) {
				R0340cell17.setCellValue(record.getR0340_non_interest().doubleValue());
				R0340cell17.setCellStyle(numberStyle);
			} else {
				R0340cell17.setCellValue("");
				R0340cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0350 - EXCEL ROW 44 ///////////
		row = sheet.getRow(43);
		if (row == null) {
			row = sheet.createRow(43);
		}

		// Column E: overdraft
		Cell R0350cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_overdraft() != null) {
				R0350cell4.setCellValue(record.getR0350_overdraft().doubleValue());
				R0350cell4.setCellStyle(numberStyle);
			} else {
				R0350cell4.setCellValue("");
				R0350cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0350cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_0_7days() != null) {
				R0350cell5.setCellValue(record.getR0350_0_7days().doubleValue());
				R0350cell5.setCellStyle(numberStyle);
			} else {
				R0350cell5.setCellValue("");
				R0350cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0350cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_8_14days() != null) {
				R0350cell6.setCellValue(record.getR0350_8_14days().doubleValue());
				R0350cell6.setCellStyle(numberStyle);
			} else {
				R0350cell6.setCellValue("");
				R0350cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0350cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_15days_1months() != null) {
				R0350cell7.setCellValue(record.getR0350_15days_1months().doubleValue());
				R0350cell7.setCellStyle(numberStyle);
			} else {
				R0350cell7.setCellValue("");
				R0350cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0350cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_1_2months() != null) {
				R0350cell8.setCellValue(record.getR0350_1_2months().doubleValue());
				R0350cell8.setCellStyle(numberStyle);
			} else {
				R0350cell8.setCellValue("");
				R0350cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0350cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_2_3months() != null) {
				R0350cell9.setCellValue(record.getR0350_2_3months().doubleValue());
				R0350cell9.setCellStyle(numberStyle);
			} else {
				R0350cell9.setCellValue("");
				R0350cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0350cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_3_6months() != null) {
				R0350cell10.setCellValue(record.getR0350_3_6months().doubleValue());
				R0350cell10.setCellStyle(numberStyle);
			} else {
				R0350cell10.setCellValue("");
				R0350cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0350cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_6_12months() != null) {
				R0350cell11.setCellValue(record.getR0350_6_12months().doubleValue());
				R0350cell11.setCellStyle(numberStyle);
			} else {
				R0350cell11.setCellValue("");
				R0350cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0350cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_1_2years() != null) {
				R0350cell12.setCellValue(record.getR0350_1_2years().doubleValue());
				R0350cell12.setCellStyle(numberStyle);
			} else {
				R0350cell12.setCellValue("");
				R0350cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0350cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_2_3years() != null) {
				R0350cell13.setCellValue(record.getR0350_2_3years().doubleValue());
				R0350cell13.setCellStyle(numberStyle);
			} else {
				R0350cell13.setCellValue("");
				R0350cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0350cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_3_4years() != null) {
				R0350cell14.setCellValue(record.getR0350_3_4years().doubleValue());
				R0350cell14.setCellStyle(numberStyle);
			} else {
				R0350cell14.setCellValue("");
				R0350cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0350cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_4_5years() != null) {
				R0350cell15.setCellValue(record.getR0350_4_5years().doubleValue());
				R0350cell15.setCellStyle(numberStyle);
			} else {
				R0350cell15.setCellValue("");
				R0350cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0350cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_5years() != null) {
				R0350cell16.setCellValue(record.getR0350_5years().doubleValue());
				R0350cell16.setCellStyle(numberStyle);
			} else {
				R0350cell16.setCellValue("");
				R0350cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0350cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0350cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0350_non_interest() != null) {
				R0350cell17.setCellValue(record.getR0350_non_interest().doubleValue());
				R0350cell17.setCellStyle(numberStyle);
			} else {
				R0350cell17.setCellValue("");
				R0350cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0360 - EXCEL ROW 45 ///////////
		row = sheet.getRow(44);
		if (row == null) {
			row = sheet.createRow(44);
		}

		// Column E: overdraft
		Cell R0360cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_overdraft() != null) {
				R0360cell4.setCellValue(record.getR0360_overdraft().doubleValue());
				R0360cell4.setCellStyle(numberStyle);
			} else {
				R0360cell4.setCellValue("");
				R0360cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0360cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_0_7days() != null) {
				R0360cell5.setCellValue(record.getR0360_0_7days().doubleValue());
				R0360cell5.setCellStyle(numberStyle);
			} else {
				R0360cell5.setCellValue("");
				R0360cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0360cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_8_14days() != null) {
				R0360cell6.setCellValue(record.getR0360_8_14days().doubleValue());
				R0360cell6.setCellStyle(numberStyle);
			} else {
				R0360cell6.setCellValue("");
				R0360cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0360cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_15days_1months() != null) {
				R0360cell7.setCellValue(record.getR0360_15days_1months().doubleValue());
				R0360cell7.setCellStyle(numberStyle);
			} else {
				R0360cell7.setCellValue("");
				R0360cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0360cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_1_2months() != null) {
				R0360cell8.setCellValue(record.getR0360_1_2months().doubleValue());
				R0360cell8.setCellStyle(numberStyle);
			} else {
				R0360cell8.setCellValue("");
				R0360cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0360cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_2_3months() != null) {
				R0360cell9.setCellValue(record.getR0360_2_3months().doubleValue());
				R0360cell9.setCellStyle(numberStyle);
			} else {
				R0360cell9.setCellValue("");
				R0360cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0360cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_3_6months() != null) {
				R0360cell10.setCellValue(record.getR0360_3_6months().doubleValue());
				R0360cell10.setCellStyle(numberStyle);
			} else {
				R0360cell10.setCellValue("");
				R0360cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0360cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_6_12months() != null) {
				R0360cell11.setCellValue(record.getR0360_6_12months().doubleValue());
				R0360cell11.setCellStyle(numberStyle);
			} else {
				R0360cell11.setCellValue("");
				R0360cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0360cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_1_2years() != null) {
				R0360cell12.setCellValue(record.getR0360_1_2years().doubleValue());
				R0360cell12.setCellStyle(numberStyle);
			} else {
				R0360cell12.setCellValue("");
				R0360cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0360cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_2_3years() != null) {
				R0360cell13.setCellValue(record.getR0360_2_3years().doubleValue());
				R0360cell13.setCellStyle(numberStyle);
			} else {
				R0360cell13.setCellValue("");
				R0360cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0360cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_3_4years() != null) {
				R0360cell14.setCellValue(record.getR0360_3_4years().doubleValue());
				R0360cell14.setCellStyle(numberStyle);
			} else {
				R0360cell14.setCellValue("");
				R0360cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0360cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_4_5years() != null) {
				R0360cell15.setCellValue(record.getR0360_4_5years().doubleValue());
				R0360cell15.setCellStyle(numberStyle);
			} else {
				R0360cell15.setCellValue("");
				R0360cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0360cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_5years() != null) {
				R0360cell16.setCellValue(record.getR0360_5years().doubleValue());
				R0360cell16.setCellStyle(numberStyle);
			} else {
				R0360cell16.setCellValue("");
				R0360cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0360cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0360cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0360_non_interest() != null) {
				R0360cell17.setCellValue(record.getR0360_non_interest().doubleValue());
				R0360cell17.setCellStyle(numberStyle);
			} else {
				R0360cell17.setCellValue("");
				R0360cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0370 - EXCEL ROW 46 ///////////
		row = sheet.getRow(45);
		if (row == null) {
			row = sheet.createRow(45);
		}

		// Column E: overdraft
		Cell R0370cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_overdraft() != null) {
				R0370cell4.setCellValue(record.getR0370_overdraft().doubleValue());
				R0370cell4.setCellStyle(numberStyle);
			} else {
				R0370cell4.setCellValue("");
				R0370cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0370cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_0_7days() != null) {
				R0370cell5.setCellValue(record.getR0370_0_7days().doubleValue());
				R0370cell5.setCellStyle(numberStyle);
			} else {
				R0370cell5.setCellValue("");
				R0370cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0370cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_8_14days() != null) {
				R0370cell6.setCellValue(record.getR0370_8_14days().doubleValue());
				R0370cell6.setCellStyle(numberStyle);
			} else {
				R0370cell6.setCellValue("");
				R0370cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0370cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_15days_1months() != null) {
				R0370cell7.setCellValue(record.getR0370_15days_1months().doubleValue());
				R0370cell7.setCellStyle(numberStyle);
			} else {
				R0370cell7.setCellValue("");
				R0370cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0370cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_1_2months() != null) {
				R0370cell8.setCellValue(record.getR0370_1_2months().doubleValue());
				R0370cell8.setCellStyle(numberStyle);
			} else {
				R0370cell8.setCellValue("");
				R0370cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0370cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_2_3months() != null) {
				R0370cell9.setCellValue(record.getR0370_2_3months().doubleValue());
				R0370cell9.setCellStyle(numberStyle);
			} else {
				R0370cell9.setCellValue("");
				R0370cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0370cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_3_6months() != null) {
				R0370cell10.setCellValue(record.getR0370_3_6months().doubleValue());
				R0370cell10.setCellStyle(numberStyle);
			} else {
				R0370cell10.setCellValue("");
				R0370cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0370cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_6_12months() != null) {
				R0370cell11.setCellValue(record.getR0370_6_12months().doubleValue());
				R0370cell11.setCellStyle(numberStyle);
			} else {
				R0370cell11.setCellValue("");
				R0370cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0370cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_1_2years() != null) {
				R0370cell12.setCellValue(record.getR0370_1_2years().doubleValue());
				R0370cell12.setCellStyle(numberStyle);
			} else {
				R0370cell12.setCellValue("");
				R0370cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0370cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_2_3years() != null) {
				R0370cell13.setCellValue(record.getR0370_2_3years().doubleValue());
				R0370cell13.setCellStyle(numberStyle);
			} else {
				R0370cell13.setCellValue("");
				R0370cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0370cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_3_4years() != null) {
				R0370cell14.setCellValue(record.getR0370_3_4years().doubleValue());
				R0370cell14.setCellStyle(numberStyle);
			} else {
				R0370cell14.setCellValue("");
				R0370cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0370cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_4_5years() != null) {
				R0370cell15.setCellValue(record.getR0370_4_5years().doubleValue());
				R0370cell15.setCellStyle(numberStyle);
			} else {
				R0370cell15.setCellValue("");
				R0370cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0370cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_5years() != null) {
				R0370cell16.setCellValue(record.getR0370_5years().doubleValue());
				R0370cell16.setCellStyle(numberStyle);
			} else {
				R0370cell16.setCellValue("");
				R0370cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0370cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0370cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0370_non_interest() != null) {
				R0370cell17.setCellValue(record.getR0370_non_interest().doubleValue());
				R0370cell17.setCellStyle(numberStyle);
			} else {
				R0370cell17.setCellValue("");
				R0370cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0380 - EXCEL ROW 47 ///////////
		row = sheet.getRow(46);
		if (row == null) {
			row = sheet.createRow(46);
		}

		// Column E: overdraft
		Cell R0380cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_overdraft() != null) {
				R0380cell4.setCellValue(record.getR0380_overdraft().doubleValue());
				R0380cell4.setCellStyle(numberStyle);
			} else {
				R0380cell4.setCellValue("");
				R0380cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0380cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_0_7days() != null) {
				R0380cell5.setCellValue(record.getR0380_0_7days().doubleValue());
				R0380cell5.setCellStyle(numberStyle);
			} else {
				R0380cell5.setCellValue("");
				R0380cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0380cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_8_14days() != null) {
				R0380cell6.setCellValue(record.getR0380_8_14days().doubleValue());
				R0380cell6.setCellStyle(numberStyle);
			} else {
				R0380cell6.setCellValue("");
				R0380cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0380cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_15days_1months() != null) {
				R0380cell7.setCellValue(record.getR0380_15days_1months().doubleValue());
				R0380cell7.setCellStyle(numberStyle);
			} else {
				R0380cell7.setCellValue("");
				R0380cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0380cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_1_2months() != null) {
				R0380cell8.setCellValue(record.getR0380_1_2months().doubleValue());
				R0380cell8.setCellStyle(numberStyle);
			} else {
				R0380cell8.setCellValue("");
				R0380cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0380cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_2_3months() != null) {
				R0380cell9.setCellValue(record.getR0380_2_3months().doubleValue());
				R0380cell9.setCellStyle(numberStyle);
			} else {
				R0380cell9.setCellValue("");
				R0380cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0380cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_3_6months() != null) {
				R0380cell10.setCellValue(record.getR0380_3_6months().doubleValue());
				R0380cell10.setCellStyle(numberStyle);
			} else {
				R0380cell10.setCellValue("");
				R0380cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0380cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_6_12months() != null) {
				R0380cell11.setCellValue(record.getR0380_6_12months().doubleValue());
				R0380cell11.setCellStyle(numberStyle);
			} else {
				R0380cell11.setCellValue("");
				R0380cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0380cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_1_2years() != null) {
				R0380cell12.setCellValue(record.getR0380_1_2years().doubleValue());
				R0380cell12.setCellStyle(numberStyle);
			} else {
				R0380cell12.setCellValue("");
				R0380cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0380cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_2_3years() != null) {
				R0380cell13.setCellValue(record.getR0380_2_3years().doubleValue());
				R0380cell13.setCellStyle(numberStyle);
			} else {
				R0380cell13.setCellValue("");
				R0380cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0380cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_3_4years() != null) {
				R0380cell14.setCellValue(record.getR0380_3_4years().doubleValue());
				R0380cell14.setCellStyle(numberStyle);
			} else {
				R0380cell14.setCellValue("");
				R0380cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0380cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_4_5years() != null) {
				R0380cell15.setCellValue(record.getR0380_4_5years().doubleValue());
				R0380cell15.setCellStyle(numberStyle);
			} else {
				R0380cell15.setCellValue("");
				R0380cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0380cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_5years() != null) {
				R0380cell16.setCellValue(record.getR0380_5years().doubleValue());
				R0380cell16.setCellStyle(numberStyle);
			} else {
				R0380cell16.setCellValue("");
				R0380cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0380cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0380cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0380_non_interest() != null) {
				R0380cell17.setCellValue(record.getR0380_non_interest().doubleValue());
				R0380cell17.setCellStyle(numberStyle);
			} else {
				R0380cell17.setCellValue("");
				R0380cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0390 - EXCEL ROW 48 ///////////
		row = sheet.getRow(47);
		if (row == null) {
			row = sheet.createRow(47);
		}

		// Column E: overdraft
		Cell R0390cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_overdraft() != null) {
				R0390cell4.setCellValue(record.getR0390_overdraft().doubleValue());
				R0390cell4.setCellStyle(numberStyle);
			} else {
				R0390cell4.setCellValue("");
				R0390cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0390cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_0_7days() != null) {
				R0390cell5.setCellValue(record.getR0390_0_7days().doubleValue());
				R0390cell5.setCellStyle(numberStyle);
			} else {
				R0390cell5.setCellValue("");
				R0390cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0390cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_8_14days() != null) {
				R0390cell6.setCellValue(record.getR0390_8_14days().doubleValue());
				R0390cell6.setCellStyle(numberStyle);
			} else {
				R0390cell6.setCellValue("");
				R0390cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0390cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_15days_1months() != null) {
				R0390cell7.setCellValue(record.getR0390_15days_1months().doubleValue());
				R0390cell7.setCellStyle(numberStyle);
			} else {
				R0390cell7.setCellValue("");
				R0390cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0390cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_1_2months() != null) {
				R0390cell8.setCellValue(record.getR0390_1_2months().doubleValue());
				R0390cell8.setCellStyle(numberStyle);
			} else {
				R0390cell8.setCellValue("");
				R0390cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0390cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_2_3months() != null) {
				R0390cell9.setCellValue(record.getR0390_2_3months().doubleValue());
				R0390cell9.setCellStyle(numberStyle);
			} else {
				R0390cell9.setCellValue("");
				R0390cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0390cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_3_6months() != null) {
				R0390cell10.setCellValue(record.getR0390_3_6months().doubleValue());
				R0390cell10.setCellStyle(numberStyle);
			} else {
				R0390cell10.setCellValue("");
				R0390cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0390cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_6_12months() != null) {
				R0390cell11.setCellValue(record.getR0390_6_12months().doubleValue());
				R0390cell11.setCellStyle(numberStyle);
			} else {
				R0390cell11.setCellValue("");
				R0390cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0390cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_1_2years() != null) {
				R0390cell12.setCellValue(record.getR0390_1_2years().doubleValue());
				R0390cell12.setCellStyle(numberStyle);
			} else {
				R0390cell12.setCellValue("");
				R0390cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0390cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_2_3years() != null) {
				R0390cell13.setCellValue(record.getR0390_2_3years().doubleValue());
				R0390cell13.setCellStyle(numberStyle);
			} else {
				R0390cell13.setCellValue("");
				R0390cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0390cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_3_4years() != null) {
				R0390cell14.setCellValue(record.getR0390_3_4years().doubleValue());
				R0390cell14.setCellStyle(numberStyle);
			} else {
				R0390cell14.setCellValue("");
				R0390cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0390cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_4_5years() != null) {
				R0390cell15.setCellValue(record.getR0390_4_5years().doubleValue());
				R0390cell15.setCellStyle(numberStyle);
			} else {
				R0390cell15.setCellValue("");
				R0390cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0390cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_5years() != null) {
				R0390cell16.setCellValue(record.getR0390_5years().doubleValue());
				R0390cell16.setCellStyle(numberStyle);
			} else {
				R0390cell16.setCellValue("");
				R0390cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0390cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0390cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0390_non_interest() != null) {
				R0390cell17.setCellValue(record.getR0390_non_interest().doubleValue());
				R0390cell17.setCellStyle(numberStyle);
			} else {
				R0390cell17.setCellValue("");
				R0390cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0400 - EXCEL ROW 49 ///////////
		row = sheet.getRow(48);
		if (row == null) {
			row = sheet.createRow(48);
		}

		// Column E: overdraft
		Cell R0400cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_overdraft() != null) {
				R0400cell4.setCellValue(record.getR0400_overdraft().doubleValue());
				R0400cell4.setCellStyle(numberStyle);
			} else {
				R0400cell4.setCellValue("");
				R0400cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0400cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_0_7days() != null) {
				R0400cell5.setCellValue(record.getR0400_0_7days().doubleValue());
				R0400cell5.setCellStyle(numberStyle);
			} else {
				R0400cell5.setCellValue("");
				R0400cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0400cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_8_14days() != null) {
				R0400cell6.setCellValue(record.getR0400_8_14days().doubleValue());
				R0400cell6.setCellStyle(numberStyle);
			} else {
				R0400cell6.setCellValue("");
				R0400cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0400cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_15days_1months() != null) {
				R0400cell7.setCellValue(record.getR0400_15days_1months().doubleValue());
				R0400cell7.setCellStyle(numberStyle);
			} else {
				R0400cell7.setCellValue("");
				R0400cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0400cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_1_2months() != null) {
				R0400cell8.setCellValue(record.getR0400_1_2months().doubleValue());
				R0400cell8.setCellStyle(numberStyle);
			} else {
				R0400cell8.setCellValue("");
				R0400cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0400cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_2_3months() != null) {
				R0400cell9.setCellValue(record.getR0400_2_3months().doubleValue());
				R0400cell9.setCellStyle(numberStyle);
			} else {
				R0400cell9.setCellValue("");
				R0400cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0400cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_3_6months() != null) {
				R0400cell10.setCellValue(record.getR0400_3_6months().doubleValue());
				R0400cell10.setCellStyle(numberStyle);
			} else {
				R0400cell10.setCellValue("");
				R0400cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0400cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_6_12months() != null) {
				R0400cell11.setCellValue(record.getR0400_6_12months().doubleValue());
				R0400cell11.setCellStyle(numberStyle);
			} else {
				R0400cell11.setCellValue("");
				R0400cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0400cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_1_2years() != null) {
				R0400cell12.setCellValue(record.getR0400_1_2years().doubleValue());
				R0400cell12.setCellStyle(numberStyle);
			} else {
				R0400cell12.setCellValue("");
				R0400cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0400cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_2_3years() != null) {
				R0400cell13.setCellValue(record.getR0400_2_3years().doubleValue());
				R0400cell13.setCellStyle(numberStyle);
			} else {
				R0400cell13.setCellValue("");
				R0400cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0400cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_3_4years() != null) {
				R0400cell14.setCellValue(record.getR0400_3_4years().doubleValue());
				R0400cell14.setCellStyle(numberStyle);
			} else {
				R0400cell14.setCellValue("");
				R0400cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0400cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_4_5years() != null) {
				R0400cell15.setCellValue(record.getR0400_4_5years().doubleValue());
				R0400cell15.setCellStyle(numberStyle);
			} else {
				R0400cell15.setCellValue("");
				R0400cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0400cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_5years() != null) {
				R0400cell16.setCellValue(record.getR0400_5years().doubleValue());
				R0400cell16.setCellStyle(numberStyle);
			} else {
				R0400cell16.setCellValue("");
				R0400cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0400cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0400cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0400_non_interest() != null) {
				R0400cell17.setCellValue(record.getR0400_non_interest().doubleValue());
				R0400cell17.setCellStyle(numberStyle);
			} else {
				R0400cell17.setCellValue("");
				R0400cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0410 - EXCEL ROW 50 ///////////
		row = sheet.getRow(49);
		if (row == null) {
			row = sheet.createRow(49);
		}

		// Column E: overdraft
		Cell R0410cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_overdraft() != null) {
				R0410cell4.setCellValue(record.getR0410_overdraft().doubleValue());
				R0410cell4.setCellStyle(numberStyle);
			} else {
				R0410cell4.setCellValue("");
				R0410cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0410cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_0_7days() != null) {
				R0410cell5.setCellValue(record.getR0410_0_7days().doubleValue());
				R0410cell5.setCellStyle(numberStyle);
			} else {
				R0410cell5.setCellValue("");
				R0410cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0410cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_8_14days() != null) {
				R0410cell6.setCellValue(record.getR0410_8_14days().doubleValue());
				R0410cell6.setCellStyle(numberStyle);
			} else {
				R0410cell6.setCellValue("");
				R0410cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0410cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_15days_1months() != null) {
				R0410cell7.setCellValue(record.getR0410_15days_1months().doubleValue());
				R0410cell7.setCellStyle(numberStyle);
			} else {
				R0410cell7.setCellValue("");
				R0410cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0410cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_1_2months() != null) {
				R0410cell8.setCellValue(record.getR0410_1_2months().doubleValue());
				R0410cell8.setCellStyle(numberStyle);
			} else {
				R0410cell8.setCellValue("");
				R0410cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0410cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_2_3months() != null) {
				R0410cell9.setCellValue(record.getR0410_2_3months().doubleValue());
				R0410cell9.setCellStyle(numberStyle);
			} else {
				R0410cell9.setCellValue("");
				R0410cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0410cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_3_6months() != null) {
				R0410cell10.setCellValue(record.getR0410_3_6months().doubleValue());
				R0410cell10.setCellStyle(numberStyle);
			} else {
				R0410cell10.setCellValue("");
				R0410cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0410cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_6_12months() != null) {
				R0410cell11.setCellValue(record.getR0410_6_12months().doubleValue());
				R0410cell11.setCellStyle(numberStyle);
			} else {
				R0410cell11.setCellValue("");
				R0410cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0410cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_1_2years() != null) {
				R0410cell12.setCellValue(record.getR0410_1_2years().doubleValue());
				R0410cell12.setCellStyle(numberStyle);
			} else {
				R0410cell12.setCellValue("");
				R0410cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0410cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_2_3years() != null) {
				R0410cell13.setCellValue(record.getR0410_2_3years().doubleValue());
				R0410cell13.setCellStyle(numberStyle);
			} else {
				R0410cell13.setCellValue("");
				R0410cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0410cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_3_4years() != null) {
				R0410cell14.setCellValue(record.getR0410_3_4years().doubleValue());
				R0410cell14.setCellStyle(numberStyle);
			} else {
				R0410cell14.setCellValue("");
				R0410cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0410cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_4_5years() != null) {
				R0410cell15.setCellValue(record.getR0410_4_5years().doubleValue());
				R0410cell15.setCellStyle(numberStyle);
			} else {
				R0410cell15.setCellValue("");
				R0410cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0410cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_5years() != null) {
				R0410cell16.setCellValue(record.getR0410_5years().doubleValue());
				R0410cell16.setCellStyle(numberStyle);
			} else {
				R0410cell16.setCellValue("");
				R0410cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0410cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0410cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0410_non_interest() != null) {
				R0410cell17.setCellValue(record.getR0410_non_interest().doubleValue());
				R0410cell17.setCellStyle(numberStyle);
			} else {
				R0410cell17.setCellValue("");
				R0410cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0420 - EXCEL ROW 51 ///////////
		row = sheet.getRow(50);
		if (row == null) {
			row = sheet.createRow(50);
		}

		// Column E: overdraft
		Cell R0420cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_overdraft() != null) {
				R0420cell4.setCellValue(record.getR0420_overdraft().doubleValue());
				R0420cell4.setCellStyle(numberStyle);
			} else {
				R0420cell4.setCellValue("");
				R0420cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0420cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_0_7days() != null) {
				R0420cell5.setCellValue(record.getR0420_0_7days().doubleValue());
				R0420cell5.setCellStyle(numberStyle);
			} else {
				R0420cell5.setCellValue("");
				R0420cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0420cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_8_14days() != null) {
				R0420cell6.setCellValue(record.getR0420_8_14days().doubleValue());
				R0420cell6.setCellStyle(numberStyle);
			} else {
				R0420cell6.setCellValue("");
				R0420cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0420cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_15days_1months() != null) {
				R0420cell7.setCellValue(record.getR0420_15days_1months().doubleValue());
				R0420cell7.setCellStyle(numberStyle);
			} else {
				R0420cell7.setCellValue("");
				R0420cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0420cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_1_2months() != null) {
				R0420cell8.setCellValue(record.getR0420_1_2months().doubleValue());
				R0420cell8.setCellStyle(numberStyle);
			} else {
				R0420cell8.setCellValue("");
				R0420cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0420cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_2_3months() != null) {
				R0420cell9.setCellValue(record.getR0420_2_3months().doubleValue());
				R0420cell9.setCellStyle(numberStyle);
			} else {
				R0420cell9.setCellValue("");
				R0420cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0420cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_3_6months() != null) {
				R0420cell10.setCellValue(record.getR0420_3_6months().doubleValue());
				R0420cell10.setCellStyle(numberStyle);
			} else {
				R0420cell10.setCellValue("");
				R0420cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0420cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_6_12months() != null) {
				R0420cell11.setCellValue(record.getR0420_6_12months().doubleValue());
				R0420cell11.setCellStyle(numberStyle);
			} else {
				R0420cell11.setCellValue("");
				R0420cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0420cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_1_2years() != null) {
				R0420cell12.setCellValue(record.getR0420_1_2years().doubleValue());
				R0420cell12.setCellStyle(numberStyle);
			} else {
				R0420cell12.setCellValue("");
				R0420cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0420cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_2_3years() != null) {
				R0420cell13.setCellValue(record.getR0420_2_3years().doubleValue());
				R0420cell13.setCellStyle(numberStyle);
			} else {
				R0420cell13.setCellValue("");
				R0420cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0420cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_3_4years() != null) {
				R0420cell14.setCellValue(record.getR0420_3_4years().doubleValue());
				R0420cell14.setCellStyle(numberStyle);
			} else {
				R0420cell14.setCellValue("");
				R0420cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0420cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_4_5years() != null) {
				R0420cell15.setCellValue(record.getR0420_4_5years().doubleValue());
				R0420cell15.setCellStyle(numberStyle);
			} else {
				R0420cell15.setCellValue("");
				R0420cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0420cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_5years() != null) {
				R0420cell16.setCellValue(record.getR0420_5years().doubleValue());
				R0420cell16.setCellStyle(numberStyle);
			} else {
				R0420cell16.setCellValue("");
				R0420cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0420cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0420cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0420_non_interest() != null) {
				R0420cell17.setCellValue(record.getR0420_non_interest().doubleValue());
				R0420cell17.setCellStyle(numberStyle);
			} else {
				R0420cell17.setCellValue("");
				R0420cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0430 - EXCEL ROW 52 ///////////
		row = sheet.getRow(51);
		if (row == null) {
			row = sheet.createRow(51);
		}

		// Column E: overdraft
		Cell R0430cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_overdraft() != null) {
				R0430cell4.setCellValue(record.getR0430_overdraft().doubleValue());
				R0430cell4.setCellStyle(numberStyle);
			} else {
				R0430cell4.setCellValue("");
				R0430cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0430cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_0_7days() != null) {
				R0430cell5.setCellValue(record.getR0430_0_7days().doubleValue());
				R0430cell5.setCellStyle(numberStyle);
			} else {
				R0430cell5.setCellValue("");
				R0430cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0430cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_8_14days() != null) {
				R0430cell6.setCellValue(record.getR0430_8_14days().doubleValue());
				R0430cell6.setCellStyle(numberStyle);
			} else {
				R0430cell6.setCellValue("");
				R0430cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0430cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_15days_1months() != null) {
				R0430cell7.setCellValue(record.getR0430_15days_1months().doubleValue());
				R0430cell7.setCellStyle(numberStyle);
			} else {
				R0430cell7.setCellValue("");
				R0430cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0430cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_1_2months() != null) {
				R0430cell8.setCellValue(record.getR0430_1_2months().doubleValue());
				R0430cell8.setCellStyle(numberStyle);
			} else {
				R0430cell8.setCellValue("");
				R0430cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0430cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_2_3months() != null) {
				R0430cell9.setCellValue(record.getR0430_2_3months().doubleValue());
				R0430cell9.setCellStyle(numberStyle);
			} else {
				R0430cell9.setCellValue("");
				R0430cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0430cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_3_6months() != null) {
				R0430cell10.setCellValue(record.getR0430_3_6months().doubleValue());
				R0430cell10.setCellStyle(numberStyle);
			} else {
				R0430cell10.setCellValue("");
				R0430cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0430cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_6_12months() != null) {
				R0430cell11.setCellValue(record.getR0430_6_12months().doubleValue());
				R0430cell11.setCellStyle(numberStyle);
			} else {
				R0430cell11.setCellValue("");
				R0430cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0430cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_1_2years() != null) {
				R0430cell12.setCellValue(record.getR0430_1_2years().doubleValue());
				R0430cell12.setCellStyle(numberStyle);
			} else {
				R0430cell12.setCellValue("");
				R0430cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0430cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_2_3years() != null) {
				R0430cell13.setCellValue(record.getR0430_2_3years().doubleValue());
				R0430cell13.setCellStyle(numberStyle);
			} else {
				R0430cell13.setCellValue("");
				R0430cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0430cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_3_4years() != null) {
				R0430cell14.setCellValue(record.getR0430_3_4years().doubleValue());
				R0430cell14.setCellStyle(numberStyle);
			} else {
				R0430cell14.setCellValue("");
				R0430cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0430cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_4_5years() != null) {
				R0430cell15.setCellValue(record.getR0430_4_5years().doubleValue());
				R0430cell15.setCellStyle(numberStyle);
			} else {
				R0430cell15.setCellValue("");
				R0430cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0430cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_5years() != null) {
				R0430cell16.setCellValue(record.getR0430_5years().doubleValue());
				R0430cell16.setCellStyle(numberStyle);
			} else {
				R0430cell16.setCellValue("");
				R0430cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0430cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0430cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0430_non_interest() != null) {
				R0430cell17.setCellValue(record.getR0430_non_interest().doubleValue());
				R0430cell17.setCellStyle(numberStyle);
			} else {
				R0430cell17.setCellValue("");
				R0430cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0440 - EXCEL ROW 53 ///////////
		row = sheet.getRow(52);
		if (row == null) {
			row = sheet.createRow(52);
		}

		// Column E: overdraft
		Cell R0440cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_overdraft() != null) {
				R0440cell4.setCellValue(record.getR0440_overdraft().doubleValue());
				R0440cell4.setCellStyle(numberStyle);
			} else {
				R0440cell4.setCellValue("");
				R0440cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0440cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_0_7days() != null) {
				R0440cell5.setCellValue(record.getR0440_0_7days().doubleValue());
				R0440cell5.setCellStyle(numberStyle);
			} else {
				R0440cell5.setCellValue("");
				R0440cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0440cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_8_14days() != null) {
				R0440cell6.setCellValue(record.getR0440_8_14days().doubleValue());
				R0440cell6.setCellStyle(numberStyle);
			} else {
				R0440cell6.setCellValue("");
				R0440cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0440cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_15days_1months() != null) {
				R0440cell7.setCellValue(record.getR0440_15days_1months().doubleValue());
				R0440cell7.setCellStyle(numberStyle);
			} else {
				R0440cell7.setCellValue("");
				R0440cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0440cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_1_2months() != null) {
				R0440cell8.setCellValue(record.getR0440_1_2months().doubleValue());
				R0440cell8.setCellStyle(numberStyle);
			} else {
				R0440cell8.setCellValue("");
				R0440cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0440cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_2_3months() != null) {
				R0440cell9.setCellValue(record.getR0440_2_3months().doubleValue());
				R0440cell9.setCellStyle(numberStyle);
			} else {
				R0440cell9.setCellValue("");
				R0440cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0440cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_3_6months() != null) {
				R0440cell10.setCellValue(record.getR0440_3_6months().doubleValue());
				R0440cell10.setCellStyle(numberStyle);
			} else {
				R0440cell10.setCellValue("");
				R0440cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0440cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_6_12months() != null) {
				R0440cell11.setCellValue(record.getR0440_6_12months().doubleValue());
				R0440cell11.setCellStyle(numberStyle);
			} else {
				R0440cell11.setCellValue("");
				R0440cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0440cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_1_2years() != null) {
				R0440cell12.setCellValue(record.getR0440_1_2years().doubleValue());
				R0440cell12.setCellStyle(numberStyle);
			} else {
				R0440cell12.setCellValue("");
				R0440cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0440cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_2_3years() != null) {
				R0440cell13.setCellValue(record.getR0440_2_3years().doubleValue());
				R0440cell13.setCellStyle(numberStyle);
			} else {
				R0440cell13.setCellValue("");
				R0440cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0440cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_3_4years() != null) {
				R0440cell14.setCellValue(record.getR0440_3_4years().doubleValue());
				R0440cell14.setCellStyle(numberStyle);
			} else {
				R0440cell14.setCellValue("");
				R0440cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0440cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_4_5years() != null) {
				R0440cell15.setCellValue(record.getR0440_4_5years().doubleValue());
				R0440cell15.setCellStyle(numberStyle);
			} else {
				R0440cell15.setCellValue("");
				R0440cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0440cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_5years() != null) {
				R0440cell16.setCellValue(record.getR0440_5years().doubleValue());
				R0440cell16.setCellStyle(numberStyle);
			} else {
				R0440cell16.setCellValue("");
				R0440cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0440cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0440cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0440_non_interest() != null) {
				R0440cell17.setCellValue(record.getR0440_non_interest().doubleValue());
				R0440cell17.setCellStyle(numberStyle);
			} else {
				R0440cell17.setCellValue("");
				R0440cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0450 - EXCEL ROW 54 ///////////
		row = sheet.getRow(53);
		if (row == null) {
			row = sheet.createRow(53);
		}

		// Column E: overdraft
		Cell R0450cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_overdraft() != null) {
				R0450cell4.setCellValue(record.getR0450_overdraft().doubleValue());
				R0450cell4.setCellStyle(numberStyle);
			} else {
				R0450cell4.setCellValue("");
				R0450cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0450cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_0_7days() != null) {
				R0450cell5.setCellValue(record.getR0450_0_7days().doubleValue());
				R0450cell5.setCellStyle(numberStyle);
			} else {
				R0450cell5.setCellValue("");
				R0450cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0450cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_8_14days() != null) {
				R0450cell6.setCellValue(record.getR0450_8_14days().doubleValue());
				R0450cell6.setCellStyle(numberStyle);
			} else {
				R0450cell6.setCellValue("");
				R0450cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0450cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_15days_1months() != null) {
				R0450cell7.setCellValue(record.getR0450_15days_1months().doubleValue());
				R0450cell7.setCellStyle(numberStyle);
			} else {
				R0450cell7.setCellValue("");
				R0450cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0450cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_1_2months() != null) {
				R0450cell8.setCellValue(record.getR0450_1_2months().doubleValue());
				R0450cell8.setCellStyle(numberStyle);
			} else {
				R0450cell8.setCellValue("");
				R0450cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0450cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_2_3months() != null) {
				R0450cell9.setCellValue(record.getR0450_2_3months().doubleValue());
				R0450cell9.setCellStyle(numberStyle);
			} else {
				R0450cell9.setCellValue("");
				R0450cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0450cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_3_6months() != null) {
				R0450cell10.setCellValue(record.getR0450_3_6months().doubleValue());
				R0450cell10.setCellStyle(numberStyle);
			} else {
				R0450cell10.setCellValue("");
				R0450cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0450cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_6_12months() != null) {
				R0450cell11.setCellValue(record.getR0450_6_12months().doubleValue());
				R0450cell11.setCellStyle(numberStyle);
			} else {
				R0450cell11.setCellValue("");
				R0450cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0450cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_1_2years() != null) {
				R0450cell12.setCellValue(record.getR0450_1_2years().doubleValue());
				R0450cell12.setCellStyle(numberStyle);
			} else {
				R0450cell12.setCellValue("");
				R0450cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0450cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_2_3years() != null) {
				R0450cell13.setCellValue(record.getR0450_2_3years().doubleValue());
				R0450cell13.setCellStyle(numberStyle);
			} else {
				R0450cell13.setCellValue("");
				R0450cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0450cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_3_4years() != null) {
				R0450cell14.setCellValue(record.getR0450_3_4years().doubleValue());
				R0450cell14.setCellStyle(numberStyle);
			} else {
				R0450cell14.setCellValue("");
				R0450cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0450cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_4_5years() != null) {
				R0450cell15.setCellValue(record.getR0450_4_5years().doubleValue());
				R0450cell15.setCellStyle(numberStyle);
			} else {
				R0450cell15.setCellValue("");
				R0450cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0450cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_5years() != null) {
				R0450cell16.setCellValue(record.getR0450_5years().doubleValue());
				R0450cell16.setCellStyle(numberStyle);
			} else {
				R0450cell16.setCellValue("");
				R0450cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0450cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0450cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0450_non_interest() != null) {
				R0450cell17.setCellValue(record.getR0450_non_interest().doubleValue());
				R0450cell17.setCellStyle(numberStyle);
			} else {
				R0450cell17.setCellValue("");
				R0450cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0460 - EXCEL ROW 55 ///////////
		row = sheet.getRow(54);
		if (row == null) {
			row = sheet.createRow(54);
		}

		// Column E: overdraft
		Cell R0460cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_overdraft() != null) {
				R0460cell4.setCellValue(record.getR0460_overdraft().doubleValue());
				R0460cell4.setCellStyle(numberStyle);
			} else {
				R0460cell4.setCellValue("");
				R0460cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0460cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_0_7days() != null) {
				R0460cell5.setCellValue(record.getR0460_0_7days().doubleValue());
				R0460cell5.setCellStyle(numberStyle);
			} else {
				R0460cell5.setCellValue("");
				R0460cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0460cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_8_14days() != null) {
				R0460cell6.setCellValue(record.getR0460_8_14days().doubleValue());
				R0460cell6.setCellStyle(numberStyle);
			} else {
				R0460cell6.setCellValue("");
				R0460cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0460cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_15days_1months() != null) {
				R0460cell7.setCellValue(record.getR0460_15days_1months().doubleValue());
				R0460cell7.setCellStyle(numberStyle);
			} else {
				R0460cell7.setCellValue("");
				R0460cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0460cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_1_2months() != null) {
				R0460cell8.setCellValue(record.getR0460_1_2months().doubleValue());
				R0460cell8.setCellStyle(numberStyle);
			} else {
				R0460cell8.setCellValue("");
				R0460cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0460cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_2_3months() != null) {
				R0460cell9.setCellValue(record.getR0460_2_3months().doubleValue());
				R0460cell9.setCellStyle(numberStyle);
			} else {
				R0460cell9.setCellValue("");
				R0460cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0460cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_3_6months() != null) {
				R0460cell10.setCellValue(record.getR0460_3_6months().doubleValue());
				R0460cell10.setCellStyle(numberStyle);
			} else {
				R0460cell10.setCellValue("");
				R0460cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0460cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_6_12months() != null) {
				R0460cell11.setCellValue(record.getR0460_6_12months().doubleValue());
				R0460cell11.setCellStyle(numberStyle);
			} else {
				R0460cell11.setCellValue("");
				R0460cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0460cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_1_2years() != null) {
				R0460cell12.setCellValue(record.getR0460_1_2years().doubleValue());
				R0460cell12.setCellStyle(numberStyle);
			} else {
				R0460cell12.setCellValue("");
				R0460cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0460cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_2_3years() != null) {
				R0460cell13.setCellValue(record.getR0460_2_3years().doubleValue());
				R0460cell13.setCellStyle(numberStyle);
			} else {
				R0460cell13.setCellValue("");
				R0460cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0460cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_3_4years() != null) {
				R0460cell14.setCellValue(record.getR0460_3_4years().doubleValue());
				R0460cell14.setCellStyle(numberStyle);
			} else {
				R0460cell14.setCellValue("");
				R0460cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0460cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_4_5years() != null) {
				R0460cell15.setCellValue(record.getR0460_4_5years().doubleValue());
				R0460cell15.setCellStyle(numberStyle);
			} else {
				R0460cell15.setCellValue("");
				R0460cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0460cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_5years() != null) {
				R0460cell16.setCellValue(record.getR0460_5years().doubleValue());
				R0460cell16.setCellStyle(numberStyle);
			} else {
				R0460cell16.setCellValue("");
				R0460cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0460cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0460cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0460_non_interest() != null) {
				R0460cell17.setCellValue(record.getR0460_non_interest().doubleValue());
				R0460cell17.setCellStyle(numberStyle);
			} else {
				R0460cell17.setCellValue("");
				R0460cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0470 - EXCEL ROW 56 ///////////
		row = sheet.getRow(55);
		if (row == null) {
			row = sheet.createRow(55);
		}

		// Column E: overdraft
		Cell R0470cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_overdraft() != null) {
				R0470cell4.setCellValue(record.getR0470_overdraft().doubleValue());
				R0470cell4.setCellStyle(numberStyle);
			} else {
				R0470cell4.setCellValue("");
				R0470cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0470cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_0_7days() != null) {
				R0470cell5.setCellValue(record.getR0470_0_7days().doubleValue());
				R0470cell5.setCellStyle(numberStyle);
			} else {
				R0470cell5.setCellValue("");
				R0470cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0470cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_8_14days() != null) {
				R0470cell6.setCellValue(record.getR0470_8_14days().doubleValue());
				R0470cell6.setCellStyle(numberStyle);
			} else {
				R0470cell6.setCellValue("");
				R0470cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0470cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_15days_1months() != null) {
				R0470cell7.setCellValue(record.getR0470_15days_1months().doubleValue());
				R0470cell7.setCellStyle(numberStyle);
			} else {
				R0470cell7.setCellValue("");
				R0470cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0470cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_1_2months() != null) {
				R0470cell8.setCellValue(record.getR0470_1_2months().doubleValue());
				R0470cell8.setCellStyle(numberStyle);
			} else {
				R0470cell8.setCellValue("");
				R0470cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0470cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_2_3months() != null) {
				R0470cell9.setCellValue(record.getR0470_2_3months().doubleValue());
				R0470cell9.setCellStyle(numberStyle);
			} else {
				R0470cell9.setCellValue("");
				R0470cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0470cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_3_6months() != null) {
				R0470cell10.setCellValue(record.getR0470_3_6months().doubleValue());
				R0470cell10.setCellStyle(numberStyle);
			} else {
				R0470cell10.setCellValue("");
				R0470cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0470cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_6_12months() != null) {
				R0470cell11.setCellValue(record.getR0470_6_12months().doubleValue());
				R0470cell11.setCellStyle(numberStyle);
			} else {
				R0470cell11.setCellValue("");
				R0470cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0470cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_1_2years() != null) {
				R0470cell12.setCellValue(record.getR0470_1_2years().doubleValue());
				R0470cell12.setCellStyle(numberStyle);
			} else {
				R0470cell12.setCellValue("");
				R0470cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0470cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_2_3years() != null) {
				R0470cell13.setCellValue(record.getR0470_2_3years().doubleValue());
				R0470cell13.setCellStyle(numberStyle);
			} else {
				R0470cell13.setCellValue("");
				R0470cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0470cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_3_4years() != null) {
				R0470cell14.setCellValue(record.getR0470_3_4years().doubleValue());
				R0470cell14.setCellStyle(numberStyle);
			} else {
				R0470cell14.setCellValue("");
				R0470cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0470cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_4_5years() != null) {
				R0470cell15.setCellValue(record.getR0470_4_5years().doubleValue());
				R0470cell15.setCellStyle(numberStyle);
			} else {
				R0470cell15.setCellValue("");
				R0470cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0470cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_5years() != null) {
				R0470cell16.setCellValue(record.getR0470_5years().doubleValue());
				R0470cell16.setCellStyle(numberStyle);
			} else {
				R0470cell16.setCellValue("");
				R0470cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0470cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0470cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0470_non_interest() != null) {
				R0470cell17.setCellValue(record.getR0470_non_interest().doubleValue());
				R0470cell17.setCellStyle(numberStyle);
			} else {
				R0470cell17.setCellValue("");
				R0470cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0480 - EXCEL ROW 57 ///////////
		row = sheet.getRow(56);
		if (row == null) {
			row = sheet.createRow(56);
		}

		// Column E: overdraft
		Cell R0480cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_overdraft() != null) {
				R0480cell4.setCellValue(record.getR0480_overdraft().doubleValue());
				R0480cell4.setCellStyle(numberStyle);
			} else {
				R0480cell4.setCellValue("");
				R0480cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0480cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_0_7days() != null) {
				R0480cell5.setCellValue(record.getR0480_0_7days().doubleValue());
				R0480cell5.setCellStyle(numberStyle);
			} else {
				R0480cell5.setCellValue("");
				R0480cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0480cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_8_14days() != null) {
				R0480cell6.setCellValue(record.getR0480_8_14days().doubleValue());
				R0480cell6.setCellStyle(numberStyle);
			} else {
				R0480cell6.setCellValue("");
				R0480cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0480cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_15days_1months() != null) {
				R0480cell7.setCellValue(record.getR0480_15days_1months().doubleValue());
				R0480cell7.setCellStyle(numberStyle);
			} else {
				R0480cell7.setCellValue("");
				R0480cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0480cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_1_2months() != null) {
				R0480cell8.setCellValue(record.getR0480_1_2months().doubleValue());
				R0480cell8.setCellStyle(numberStyle);
			} else {
				R0480cell8.setCellValue("");
				R0480cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0480cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_2_3months() != null) {
				R0480cell9.setCellValue(record.getR0480_2_3months().doubleValue());
				R0480cell9.setCellStyle(numberStyle);
			} else {
				R0480cell9.setCellValue("");
				R0480cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0480cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_3_6months() != null) {
				R0480cell10.setCellValue(record.getR0480_3_6months().doubleValue());
				R0480cell10.setCellStyle(numberStyle);
			} else {
				R0480cell10.setCellValue("");
				R0480cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0480cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_6_12months() != null) {
				R0480cell11.setCellValue(record.getR0480_6_12months().doubleValue());
				R0480cell11.setCellStyle(numberStyle);
			} else {
				R0480cell11.setCellValue("");
				R0480cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0480cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_1_2years() != null) {
				R0480cell12.setCellValue(record.getR0480_1_2years().doubleValue());
				R0480cell12.setCellStyle(numberStyle);
			} else {
				R0480cell12.setCellValue("");
				R0480cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0480cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_2_3years() != null) {
				R0480cell13.setCellValue(record.getR0480_2_3years().doubleValue());
				R0480cell13.setCellStyle(numberStyle);
			} else {
				R0480cell13.setCellValue("");
				R0480cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0480cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_3_4years() != null) {
				R0480cell14.setCellValue(record.getR0480_3_4years().doubleValue());
				R0480cell14.setCellStyle(numberStyle);
			} else {
				R0480cell14.setCellValue("");
				R0480cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0480cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_4_5years() != null) {
				R0480cell15.setCellValue(record.getR0480_4_5years().doubleValue());
				R0480cell15.setCellStyle(numberStyle);
			} else {
				R0480cell15.setCellValue("");
				R0480cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0480cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_5years() != null) {
				R0480cell16.setCellValue(record.getR0480_5years().doubleValue());
				R0480cell16.setCellStyle(numberStyle);
			} else {
				R0480cell16.setCellValue("");
				R0480cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0480cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0480cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0480_non_interest() != null) {
				R0480cell17.setCellValue(record.getR0480_non_interest().doubleValue());
				R0480cell17.setCellStyle(numberStyle);
			} else {
				R0480cell17.setCellValue("");
				R0480cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0490 - EXCEL ROW 58 ///////////
		row = sheet.getRow(57);
		if (row == null) {
			row = sheet.createRow(57);
		}

		// Column E: overdraft
		Cell R0490cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_overdraft() != null) {
				R0490cell4.setCellValue(record.getR0490_overdraft().doubleValue());
				R0490cell4.setCellStyle(numberStyle);
			} else {
				R0490cell4.setCellValue("");
				R0490cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0490cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_0_7days() != null) {
				R0490cell5.setCellValue(record.getR0490_0_7days().doubleValue());
				R0490cell5.setCellStyle(numberStyle);
			} else {
				R0490cell5.setCellValue("");
				R0490cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0490cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_8_14days() != null) {
				R0490cell6.setCellValue(record.getR0490_8_14days().doubleValue());
				R0490cell6.setCellStyle(numberStyle);
			} else {
				R0490cell6.setCellValue("");
				R0490cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0490cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_15days_1months() != null) {
				R0490cell7.setCellValue(record.getR0490_15days_1months().doubleValue());
				R0490cell7.setCellStyle(numberStyle);
			} else {
				R0490cell7.setCellValue("");
				R0490cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0490cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_1_2months() != null) {
				R0490cell8.setCellValue(record.getR0490_1_2months().doubleValue());
				R0490cell8.setCellStyle(numberStyle);
			} else {
				R0490cell8.setCellValue("");
				R0490cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0490cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_2_3months() != null) {
				R0490cell9.setCellValue(record.getR0490_2_3months().doubleValue());
				R0490cell9.setCellStyle(numberStyle);
			} else {
				R0490cell9.setCellValue("");
				R0490cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0490cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_3_6months() != null) {
				R0490cell10.setCellValue(record.getR0490_3_6months().doubleValue());
				R0490cell10.setCellStyle(numberStyle);
			} else {
				R0490cell10.setCellValue("");
				R0490cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0490cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_6_12months() != null) {
				R0490cell11.setCellValue(record.getR0490_6_12months().doubleValue());
				R0490cell11.setCellStyle(numberStyle);
			} else {
				R0490cell11.setCellValue("");
				R0490cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0490cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_1_2years() != null) {
				R0490cell12.setCellValue(record.getR0490_1_2years().doubleValue());
				R0490cell12.setCellStyle(numberStyle);
			} else {
				R0490cell12.setCellValue("");
				R0490cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0490cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_2_3years() != null) {
				R0490cell13.setCellValue(record.getR0490_2_3years().doubleValue());
				R0490cell13.setCellStyle(numberStyle);
			} else {
				R0490cell13.setCellValue("");
				R0490cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0490cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_3_4years() != null) {
				R0490cell14.setCellValue(record.getR0490_3_4years().doubleValue());
				R0490cell14.setCellStyle(numberStyle);
			} else {
				R0490cell14.setCellValue("");
				R0490cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0490cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_4_5years() != null) {
				R0490cell15.setCellValue(record.getR0490_4_5years().doubleValue());
				R0490cell15.setCellStyle(numberStyle);
			} else {
				R0490cell15.setCellValue("");
				R0490cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0490cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_5years() != null) {
				R0490cell16.setCellValue(record.getR0490_5years().doubleValue());
				R0490cell16.setCellStyle(numberStyle);
			} else {
				R0490cell16.setCellValue("");
				R0490cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0490cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0490cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0490_non_interest() != null) {
				R0490cell17.setCellValue(record.getR0490_non_interest().doubleValue());
				R0490cell17.setCellStyle(numberStyle);
			} else {
				R0490cell17.setCellValue("");
				R0490cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0500 - EXCEL ROW 59 ///////////
		row = sheet.getRow(58);
		if (row == null) {
			row = sheet.createRow(58);
		}

		// Column E: overdraft
		Cell R0500cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_overdraft() != null) {
				R0500cell4.setCellValue(record.getR0500_overdraft().doubleValue());
				R0500cell4.setCellStyle(numberStyle);
			} else {
				R0500cell4.setCellValue("");
				R0500cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0500cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_0_7days() != null) {
				R0500cell5.setCellValue(record.getR0500_0_7days().doubleValue());
				R0500cell5.setCellStyle(numberStyle);
			} else {
				R0500cell5.setCellValue("");
				R0500cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0500cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_8_14days() != null) {
				R0500cell6.setCellValue(record.getR0500_8_14days().doubleValue());
				R0500cell6.setCellStyle(numberStyle);
			} else {
				R0500cell6.setCellValue("");
				R0500cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0500cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_15days_1months() != null) {
				R0500cell7.setCellValue(record.getR0500_15days_1months().doubleValue());
				R0500cell7.setCellStyle(numberStyle);
			} else {
				R0500cell7.setCellValue("");
				R0500cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0500cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_1_2months() != null) {
				R0500cell8.setCellValue(record.getR0500_1_2months().doubleValue());
				R0500cell8.setCellStyle(numberStyle);
			} else {
				R0500cell8.setCellValue("");
				R0500cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0500cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_2_3months() != null) {
				R0500cell9.setCellValue(record.getR0500_2_3months().doubleValue());
				R0500cell9.setCellStyle(numberStyle);
			} else {
				R0500cell9.setCellValue("");
				R0500cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0500cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_3_6months() != null) {
				R0500cell10.setCellValue(record.getR0500_3_6months().doubleValue());
				R0500cell10.setCellStyle(numberStyle);
			} else {
				R0500cell10.setCellValue("");
				R0500cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0500cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_6_12months() != null) {
				R0500cell11.setCellValue(record.getR0500_6_12months().doubleValue());
				R0500cell11.setCellStyle(numberStyle);
			} else {
				R0500cell11.setCellValue("");
				R0500cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0500cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_1_2years() != null) {
				R0500cell12.setCellValue(record.getR0500_1_2years().doubleValue());
				R0500cell12.setCellStyle(numberStyle);
			} else {
				R0500cell12.setCellValue("");
				R0500cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0500cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_2_3years() != null) {
				R0500cell13.setCellValue(record.getR0500_2_3years().doubleValue());
				R0500cell13.setCellStyle(numberStyle);
			} else {
				R0500cell13.setCellValue("");
				R0500cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0500cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_3_4years() != null) {
				R0500cell14.setCellValue(record.getR0500_3_4years().doubleValue());
				R0500cell14.setCellStyle(numberStyle);
			} else {
				R0500cell14.setCellValue("");
				R0500cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0500cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_4_5years() != null) {
				R0500cell15.setCellValue(record.getR0500_4_5years().doubleValue());
				R0500cell15.setCellStyle(numberStyle);
			} else {
				R0500cell15.setCellValue("");
				R0500cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0500cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_5years() != null) {
				R0500cell16.setCellValue(record.getR0500_5years().doubleValue());
				R0500cell16.setCellStyle(numberStyle);
			} else {
				R0500cell16.setCellValue("");
				R0500cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0500cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0500cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record.getR0500_non_interest() != null) {
				R0500cell17.setCellValue(record.getR0500_non_interest().doubleValue());
				R0500cell17.setCellStyle(numberStyle);
			} else {
				R0500cell17.setCellValue("");
				R0500cell17.setCellStyle(textStyle);
			}
		}
	}

	private void writeBRF2_5Table2(Sheet sheet, CBUAE_BRF2_5_Summary_Entity2 record1, CellStyle numberStyle,
			CellStyle textStyle) {
		Row row;

		/////////// R0510 - EXCEL ROW 60 ///////////
		row = sheet.getRow(59);
		if (row == null) {
			row = sheet.createRow(59);
		}

		// Column E: overdraft
		Cell R0510cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_overdraft() != null) {
				R0510cell4.setCellValue(record1.getR0510_overdraft().doubleValue());
				R0510cell4.setCellStyle(numberStyle);
			} else {
				R0510cell4.setCellValue("");
				R0510cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0510cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_0_7days() != null) {
				R0510cell5.setCellValue(record1.getR0510_0_7days().doubleValue());
				R0510cell5.setCellStyle(numberStyle);
			} else {
				R0510cell5.setCellValue("");
				R0510cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0510cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_8_14days() != null) {
				R0510cell6.setCellValue(record1.getR0510_8_14days().doubleValue());
				R0510cell6.setCellStyle(numberStyle);
			} else {
				R0510cell6.setCellValue("");
				R0510cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0510cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_15days_1months() != null) {
				R0510cell7.setCellValue(record1.getR0510_15days_1months().doubleValue());
				R0510cell7.setCellStyle(numberStyle);
			} else {
				R0510cell7.setCellValue("");
				R0510cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0510cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_1_2months() != null) {
				R0510cell8.setCellValue(record1.getR0510_1_2months().doubleValue());
				R0510cell8.setCellStyle(numberStyle);
			} else {
				R0510cell8.setCellValue("");
				R0510cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0510cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_2_3months() != null) {
				R0510cell9.setCellValue(record1.getR0510_2_3months().doubleValue());
				R0510cell9.setCellStyle(numberStyle);
			} else {
				R0510cell9.setCellValue("");
				R0510cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0510cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_3_6months() != null) {
				R0510cell10.setCellValue(record1.getR0510_3_6months().doubleValue());
				R0510cell10.setCellStyle(numberStyle);
			} else {
				R0510cell10.setCellValue("");
				R0510cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0510cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_6_12months() != null) {
				R0510cell11.setCellValue(record1.getR0510_6_12months().doubleValue());
				R0510cell11.setCellStyle(numberStyle);
			} else {
				R0510cell11.setCellValue("");
				R0510cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0510cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_1_2years() != null) {
				R0510cell12.setCellValue(record1.getR0510_1_2years().doubleValue());
				R0510cell12.setCellStyle(numberStyle);
			} else {
				R0510cell12.setCellValue("");
				R0510cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0510cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_2_3years() != null) {
				R0510cell13.setCellValue(record1.getR0510_2_3years().doubleValue());
				R0510cell13.setCellStyle(numberStyle);
			} else {
				R0510cell13.setCellValue("");
				R0510cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0510cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_3_4years() != null) {
				R0510cell14.setCellValue(record1.getR0510_3_4years().doubleValue());
				R0510cell14.setCellStyle(numberStyle);
			} else {
				R0510cell14.setCellValue("");
				R0510cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0510cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_4_5years() != null) {
				R0510cell15.setCellValue(record1.getR0510_4_5years().doubleValue());
				R0510cell15.setCellStyle(numberStyle);
			} else {
				R0510cell15.setCellValue("");
				R0510cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0510cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_5years() != null) {
				R0510cell16.setCellValue(record1.getR0510_5years().doubleValue());
				R0510cell16.setCellStyle(numberStyle);
			} else {
				R0510cell16.setCellValue("");
				R0510cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0510cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0510cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0510_non_interest() != null) {
				R0510cell17.setCellValue(record1.getR0510_non_interest().doubleValue());
				R0510cell17.setCellStyle(numberStyle);
			} else {
				R0510cell17.setCellValue("");
				R0510cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0520 - EXCEL ROW 61 ///////////
		row = sheet.getRow(60);
		if (row == null) {
			row = sheet.createRow(60);
		}

		// Column E: overdraft
		Cell R0520cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_overdraft() != null) {
				R0520cell4.setCellValue(record1.getR0520_overdraft().doubleValue());
				R0520cell4.setCellStyle(numberStyle);
			} else {
				R0520cell4.setCellValue("");
				R0520cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0520cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_0_7days() != null) {
				R0520cell5.setCellValue(record1.getR0520_0_7days().doubleValue());
				R0520cell5.setCellStyle(numberStyle);
			} else {
				R0520cell5.setCellValue("");
				R0520cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0520cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_8_14days() != null) {
				R0520cell6.setCellValue(record1.getR0520_8_14days().doubleValue());
				R0520cell6.setCellStyle(numberStyle);
			} else {
				R0520cell6.setCellValue("");
				R0520cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0520cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_15days_1months() != null) {
				R0520cell7.setCellValue(record1.getR0520_15days_1months().doubleValue());
				R0520cell7.setCellStyle(numberStyle);
			} else {
				R0520cell7.setCellValue("");
				R0520cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0520cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_1_2months() != null) {
				R0520cell8.setCellValue(record1.getR0520_1_2months().doubleValue());
				R0520cell8.setCellStyle(numberStyle);
			} else {
				R0520cell8.setCellValue("");
				R0520cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0520cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_2_3months() != null) {
				R0520cell9.setCellValue(record1.getR0520_2_3months().doubleValue());
				R0520cell9.setCellStyle(numberStyle);
			} else {
				R0520cell9.setCellValue("");
				R0520cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0520cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_3_6months() != null) {
				R0520cell10.setCellValue(record1.getR0520_3_6months().doubleValue());
				R0520cell10.setCellStyle(numberStyle);
			} else {
				R0520cell10.setCellValue("");
				R0520cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0520cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_6_12months() != null) {
				R0520cell11.setCellValue(record1.getR0520_6_12months().doubleValue());
				R0520cell11.setCellStyle(numberStyle);
			} else {
				R0520cell11.setCellValue("");
				R0520cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0520cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_1_2years() != null) {
				R0520cell12.setCellValue(record1.getR0520_1_2years().doubleValue());
				R0520cell12.setCellStyle(numberStyle);
			} else {
				R0520cell12.setCellValue("");
				R0520cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0520cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_2_3years() != null) {
				R0520cell13.setCellValue(record1.getR0520_2_3years().doubleValue());
				R0520cell13.setCellStyle(numberStyle);
			} else {
				R0520cell13.setCellValue("");
				R0520cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0520cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_3_4years() != null) {
				R0520cell14.setCellValue(record1.getR0520_3_4years().doubleValue());
				R0520cell14.setCellStyle(numberStyle);
			} else {
				R0520cell14.setCellValue("");
				R0520cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0520cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_4_5years() != null) {
				R0520cell15.setCellValue(record1.getR0520_4_5years().doubleValue());
				R0520cell15.setCellStyle(numberStyle);
			} else {
				R0520cell15.setCellValue("");
				R0520cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0520cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_5years() != null) {
				R0520cell16.setCellValue(record1.getR0520_5years().doubleValue());
				R0520cell16.setCellStyle(numberStyle);
			} else {
				R0520cell16.setCellValue("");
				R0520cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0520cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0520cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0520_non_interest() != null) {
				R0520cell17.setCellValue(record1.getR0520_non_interest().doubleValue());
				R0520cell17.setCellStyle(numberStyle);
			} else {
				R0520cell17.setCellValue("");
				R0520cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0530 - EXCEL ROW 62 ///////////
		row = sheet.getRow(61);
		if (row == null) {
			row = sheet.createRow(61);
		}

		// Column E: overdraft
		Cell R0530cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_overdraft() != null) {
				R0530cell4.setCellValue(record1.getR0530_overdraft().doubleValue());
				R0530cell4.setCellStyle(numberStyle);
			} else {
				R0530cell4.setCellValue("");
				R0530cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0530cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_0_7days() != null) {
				R0530cell5.setCellValue(record1.getR0530_0_7days().doubleValue());
				R0530cell5.setCellStyle(numberStyle);
			} else {
				R0530cell5.setCellValue("");
				R0530cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0530cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_8_14days() != null) {
				R0530cell6.setCellValue(record1.getR0530_8_14days().doubleValue());
				R0530cell6.setCellStyle(numberStyle);
			} else {
				R0530cell6.setCellValue("");
				R0530cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0530cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_15days_1months() != null) {
				R0530cell7.setCellValue(record1.getR0530_15days_1months().doubleValue());
				R0530cell7.setCellStyle(numberStyle);
			} else {
				R0530cell7.setCellValue("");
				R0530cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0530cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_1_2months() != null) {
				R0530cell8.setCellValue(record1.getR0530_1_2months().doubleValue());
				R0530cell8.setCellStyle(numberStyle);
			} else {
				R0530cell8.setCellValue("");
				R0530cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0530cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_2_3months() != null) {
				R0530cell9.setCellValue(record1.getR0530_2_3months().doubleValue());
				R0530cell9.setCellStyle(numberStyle);
			} else {
				R0530cell9.setCellValue("");
				R0530cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0530cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_3_6months() != null) {
				R0530cell10.setCellValue(record1.getR0530_3_6months().doubleValue());
				R0530cell10.setCellStyle(numberStyle);
			} else {
				R0530cell10.setCellValue("");
				R0530cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0530cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_6_12months() != null) {
				R0530cell11.setCellValue(record1.getR0530_6_12months().doubleValue());
				R0530cell11.setCellStyle(numberStyle);
			} else {
				R0530cell11.setCellValue("");
				R0530cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0530cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_1_2years() != null) {
				R0530cell12.setCellValue(record1.getR0530_1_2years().doubleValue());
				R0530cell12.setCellStyle(numberStyle);
			} else {
				R0530cell12.setCellValue("");
				R0530cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0530cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_2_3years() != null) {
				R0530cell13.setCellValue(record1.getR0530_2_3years().doubleValue());
				R0530cell13.setCellStyle(numberStyle);
			} else {
				R0530cell13.setCellValue("");
				R0530cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0530cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_3_4years() != null) {
				R0530cell14.setCellValue(record1.getR0530_3_4years().doubleValue());
				R0530cell14.setCellStyle(numberStyle);
			} else {
				R0530cell14.setCellValue("");
				R0530cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0530cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_4_5years() != null) {
				R0530cell15.setCellValue(record1.getR0530_4_5years().doubleValue());
				R0530cell15.setCellStyle(numberStyle);
			} else {
				R0530cell15.setCellValue("");
				R0530cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0530cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_5years() != null) {
				R0530cell16.setCellValue(record1.getR0530_5years().doubleValue());
				R0530cell16.setCellStyle(numberStyle);
			} else {
				R0530cell16.setCellValue("");
				R0530cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0530cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0530cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0530_non_interest() != null) {
				R0530cell17.setCellValue(record1.getR0530_non_interest().doubleValue());
				R0530cell17.setCellStyle(numberStyle);
			} else {
				R0530cell17.setCellValue("");
				R0530cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0540 - EXCEL ROW 63 ///////////
		row = sheet.getRow(62);
		if (row == null) {
			row = sheet.createRow(62);
		}

		// Column E: overdraft
		Cell R0540cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_overdraft() != null) {
				R0540cell4.setCellValue(record1.getR0540_overdraft().doubleValue());
				R0540cell4.setCellStyle(numberStyle);
			} else {
				R0540cell4.setCellValue("");
				R0540cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0540cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_0_7days() != null) {
				R0540cell5.setCellValue(record1.getR0540_0_7days().doubleValue());
				R0540cell5.setCellStyle(numberStyle);
			} else {
				R0540cell5.setCellValue("");
				R0540cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0540cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_8_14days() != null) {
				R0540cell6.setCellValue(record1.getR0540_8_14days().doubleValue());
				R0540cell6.setCellStyle(numberStyle);
			} else {
				R0540cell6.setCellValue("");
				R0540cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0540cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_15days_1months() != null) {
				R0540cell7.setCellValue(record1.getR0540_15days_1months().doubleValue());
				R0540cell7.setCellStyle(numberStyle);
			} else {
				R0540cell7.setCellValue("");
				R0540cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0540cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_1_2months() != null) {
				R0540cell8.setCellValue(record1.getR0540_1_2months().doubleValue());
				R0540cell8.setCellStyle(numberStyle);
			} else {
				R0540cell8.setCellValue("");
				R0540cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0540cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_2_3months() != null) {
				R0540cell9.setCellValue(record1.getR0540_2_3months().doubleValue());
				R0540cell9.setCellStyle(numberStyle);
			} else {
				R0540cell9.setCellValue("");
				R0540cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0540cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_3_6months() != null) {
				R0540cell10.setCellValue(record1.getR0540_3_6months().doubleValue());
				R0540cell10.setCellStyle(numberStyle);
			} else {
				R0540cell10.setCellValue("");
				R0540cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0540cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_6_12months() != null) {
				R0540cell11.setCellValue(record1.getR0540_6_12months().doubleValue());
				R0540cell11.setCellStyle(numberStyle);
			} else {
				R0540cell11.setCellValue("");
				R0540cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0540cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_1_2years() != null) {
				R0540cell12.setCellValue(record1.getR0540_1_2years().doubleValue());
				R0540cell12.setCellStyle(numberStyle);
			} else {
				R0540cell12.setCellValue("");
				R0540cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0540cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_2_3years() != null) {
				R0540cell13.setCellValue(record1.getR0540_2_3years().doubleValue());
				R0540cell13.setCellStyle(numberStyle);
			} else {
				R0540cell13.setCellValue("");
				R0540cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0540cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_3_4years() != null) {
				R0540cell14.setCellValue(record1.getR0540_3_4years().doubleValue());
				R0540cell14.setCellStyle(numberStyle);
			} else {
				R0540cell14.setCellValue("");
				R0540cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0540cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_4_5years() != null) {
				R0540cell15.setCellValue(record1.getR0540_4_5years().doubleValue());
				R0540cell15.setCellStyle(numberStyle);
			} else {
				R0540cell15.setCellValue("");
				R0540cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0540cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_5years() != null) {
				R0540cell16.setCellValue(record1.getR0540_5years().doubleValue());
				R0540cell16.setCellStyle(numberStyle);
			} else {
				R0540cell16.setCellValue("");
				R0540cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0540cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0540cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0540_non_interest() != null) {
				R0540cell17.setCellValue(record1.getR0540_non_interest().doubleValue());
				R0540cell17.setCellStyle(numberStyle);
			} else {
				R0540cell17.setCellValue("");
				R0540cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0550 - EXCEL ROW 64 ///////////
		row = sheet.getRow(63);
		if (row == null) {
			row = sheet.createRow(63);
		}

		// Column E: overdraft
		Cell R0550cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_overdraft() != null) {
				R0550cell4.setCellValue(record1.getR0550_overdraft().doubleValue());
				R0550cell4.setCellStyle(numberStyle);
			} else {
				R0550cell4.setCellValue("");
				R0550cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0550cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_0_7days() != null) {
				R0550cell5.setCellValue(record1.getR0550_0_7days().doubleValue());
				R0550cell5.setCellStyle(numberStyle);
			} else {
				R0550cell5.setCellValue("");
				R0550cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0550cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_8_14days() != null) {
				R0550cell6.setCellValue(record1.getR0550_8_14days().doubleValue());
				R0550cell6.setCellStyle(numberStyle);
			} else {
				R0550cell6.setCellValue("");
				R0550cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0550cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_15days_1months() != null) {
				R0550cell7.setCellValue(record1.getR0550_15days_1months().doubleValue());
				R0550cell7.setCellStyle(numberStyle);
			} else {
				R0550cell7.setCellValue("");
				R0550cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0550cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_1_2months() != null) {
				R0550cell8.setCellValue(record1.getR0550_1_2months().doubleValue());
				R0550cell8.setCellStyle(numberStyle);
			} else {
				R0550cell8.setCellValue("");
				R0550cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0550cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_2_3months() != null) {
				R0550cell9.setCellValue(record1.getR0550_2_3months().doubleValue());
				R0550cell9.setCellStyle(numberStyle);
			} else {
				R0550cell9.setCellValue("");
				R0550cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0550cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_3_6months() != null) {
				R0550cell10.setCellValue(record1.getR0550_3_6months().doubleValue());
				R0550cell10.setCellStyle(numberStyle);
			} else {
				R0550cell10.setCellValue("");
				R0550cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0550cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_6_12months() != null) {
				R0550cell11.setCellValue(record1.getR0550_6_12months().doubleValue());
				R0550cell11.setCellStyle(numberStyle);
			} else {
				R0550cell11.setCellValue("");
				R0550cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0550cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_1_2years() != null) {
				R0550cell12.setCellValue(record1.getR0550_1_2years().doubleValue());
				R0550cell12.setCellStyle(numberStyle);
			} else {
				R0550cell12.setCellValue("");
				R0550cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0550cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_2_3years() != null) {
				R0550cell13.setCellValue(record1.getR0550_2_3years().doubleValue());
				R0550cell13.setCellStyle(numberStyle);
			} else {
				R0550cell13.setCellValue("");
				R0550cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0550cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_3_4years() != null) {
				R0550cell14.setCellValue(record1.getR0550_3_4years().doubleValue());
				R0550cell14.setCellStyle(numberStyle);
			} else {
				R0550cell14.setCellValue("");
				R0550cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0550cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_4_5years() != null) {
				R0550cell15.setCellValue(record1.getR0550_4_5years().doubleValue());
				R0550cell15.setCellStyle(numberStyle);
			} else {
				R0550cell15.setCellValue("");
				R0550cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0550cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_5years() != null) {
				R0550cell16.setCellValue(record1.getR0550_5years().doubleValue());
				R0550cell16.setCellStyle(numberStyle);
			} else {
				R0550cell16.setCellValue("");
				R0550cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0550cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0550cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0550_non_interest() != null) {
				R0550cell17.setCellValue(record1.getR0550_non_interest().doubleValue());
				R0550cell17.setCellStyle(numberStyle);
			} else {
				R0550cell17.setCellValue("");
				R0550cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0560 - EXCEL ROW 65 ///////////
		row = sheet.getRow(64);
		if (row == null) {
			row = sheet.createRow(64);
		}

		// Column E: overdraft
		Cell R0560cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_overdraft() != null) {
				R0560cell4.setCellValue(record1.getR0560_overdraft().doubleValue());
				R0560cell4.setCellStyle(numberStyle);
			} else {
				R0560cell4.setCellValue("");
				R0560cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0560cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_0_7days() != null) {
				R0560cell5.setCellValue(record1.getR0560_0_7days().doubleValue());
				R0560cell5.setCellStyle(numberStyle);
			} else {
				R0560cell5.setCellValue("");
				R0560cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0560cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_8_14days() != null) {
				R0560cell6.setCellValue(record1.getR0560_8_14days().doubleValue());
				R0560cell6.setCellStyle(numberStyle);
			} else {
				R0560cell6.setCellValue("");
				R0560cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0560cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_15days_1months() != null) {
				R0560cell7.setCellValue(record1.getR0560_15days_1months().doubleValue());
				R0560cell7.setCellStyle(numberStyle);
			} else {
				R0560cell7.setCellValue("");
				R0560cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0560cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_1_2months() != null) {
				R0560cell8.setCellValue(record1.getR0560_1_2months().doubleValue());
				R0560cell8.setCellStyle(numberStyle);
			} else {
				R0560cell8.setCellValue("");
				R0560cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0560cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_2_3months() != null) {
				R0560cell9.setCellValue(record1.getR0560_2_3months().doubleValue());
				R0560cell9.setCellStyle(numberStyle);
			} else {
				R0560cell9.setCellValue("");
				R0560cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0560cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_3_6months() != null) {
				R0560cell10.setCellValue(record1.getR0560_3_6months().doubleValue());
				R0560cell10.setCellStyle(numberStyle);
			} else {
				R0560cell10.setCellValue("");
				R0560cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0560cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_6_12months() != null) {
				R0560cell11.setCellValue(record1.getR0560_6_12months().doubleValue());
				R0560cell11.setCellStyle(numberStyle);
			} else {
				R0560cell11.setCellValue("");
				R0560cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0560cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_1_2years() != null) {
				R0560cell12.setCellValue(record1.getR0560_1_2years().doubleValue());
				R0560cell12.setCellStyle(numberStyle);
			} else {
				R0560cell12.setCellValue("");
				R0560cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0560cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_2_3years() != null) {
				R0560cell13.setCellValue(record1.getR0560_2_3years().doubleValue());
				R0560cell13.setCellStyle(numberStyle);
			} else {
				R0560cell13.setCellValue("");
				R0560cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0560cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_3_4years() != null) {
				R0560cell14.setCellValue(record1.getR0560_3_4years().doubleValue());
				R0560cell14.setCellStyle(numberStyle);
			} else {
				R0560cell14.setCellValue("");
				R0560cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0560cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_4_5years() != null) {
				R0560cell15.setCellValue(record1.getR0560_4_5years().doubleValue());
				R0560cell15.setCellStyle(numberStyle);
			} else {
				R0560cell15.setCellValue("");
				R0560cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0560cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_5years() != null) {
				R0560cell16.setCellValue(record1.getR0560_5years().doubleValue());
				R0560cell16.setCellStyle(numberStyle);
			} else {
				R0560cell16.setCellValue("");
				R0560cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0560cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0560cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0560_non_interest() != null) {
				R0560cell17.setCellValue(record1.getR0560_non_interest().doubleValue());
				R0560cell17.setCellStyle(numberStyle);
			} else {
				R0560cell17.setCellValue("");
				R0560cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0570 - EXCEL ROW 66 ///////////
		row = sheet.getRow(65);
		if (row == null) {
			row = sheet.createRow(65);
		}

		// Column E: overdraft
		Cell R0570cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_overdraft() != null) {
				R0570cell4.setCellValue(record1.getR0570_overdraft().doubleValue());
				R0570cell4.setCellStyle(numberStyle);
			} else {
				R0570cell4.setCellValue("");
				R0570cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0570cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_0_7days() != null) {
				R0570cell5.setCellValue(record1.getR0570_0_7days().doubleValue());
				R0570cell5.setCellStyle(numberStyle);
			} else {
				R0570cell5.setCellValue("");
				R0570cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0570cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_8_14days() != null) {
				R0570cell6.setCellValue(record1.getR0570_8_14days().doubleValue());
				R0570cell6.setCellStyle(numberStyle);
			} else {
				R0570cell6.setCellValue("");
				R0570cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0570cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_15days_1months() != null) {
				R0570cell7.setCellValue(record1.getR0570_15days_1months().doubleValue());
				R0570cell7.setCellStyle(numberStyle);
			} else {
				R0570cell7.setCellValue("");
				R0570cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0570cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_1_2months() != null) {
				R0570cell8.setCellValue(record1.getR0570_1_2months().doubleValue());
				R0570cell8.setCellStyle(numberStyle);
			} else {
				R0570cell8.setCellValue("");
				R0570cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0570cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_2_3months() != null) {
				R0570cell9.setCellValue(record1.getR0570_2_3months().doubleValue());
				R0570cell9.setCellStyle(numberStyle);
			} else {
				R0570cell9.setCellValue("");
				R0570cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0570cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_3_6months() != null) {
				R0570cell10.setCellValue(record1.getR0570_3_6months().doubleValue());
				R0570cell10.setCellStyle(numberStyle);
			} else {
				R0570cell10.setCellValue("");
				R0570cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0570cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_6_12months() != null) {
				R0570cell11.setCellValue(record1.getR0570_6_12months().doubleValue());
				R0570cell11.setCellStyle(numberStyle);
			} else {
				R0570cell11.setCellValue("");
				R0570cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0570cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_1_2years() != null) {
				R0570cell12.setCellValue(record1.getR0570_1_2years().doubleValue());
				R0570cell12.setCellStyle(numberStyle);
			} else {
				R0570cell12.setCellValue("");
				R0570cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0570cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_2_3years() != null) {
				R0570cell13.setCellValue(record1.getR0570_2_3years().doubleValue());
				R0570cell13.setCellStyle(numberStyle);
			} else {
				R0570cell13.setCellValue("");
				R0570cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0570cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_3_4years() != null) {
				R0570cell14.setCellValue(record1.getR0570_3_4years().doubleValue());
				R0570cell14.setCellStyle(numberStyle);
			} else {
				R0570cell14.setCellValue("");
				R0570cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0570cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_4_5years() != null) {
				R0570cell15.setCellValue(record1.getR0570_4_5years().doubleValue());
				R0570cell15.setCellStyle(numberStyle);
			} else {
				R0570cell15.setCellValue("");
				R0570cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0570cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_5years() != null) {
				R0570cell16.setCellValue(record1.getR0570_5years().doubleValue());
				R0570cell16.setCellStyle(numberStyle);
			} else {
				R0570cell16.setCellValue("");
				R0570cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0570cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0570cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0570_non_interest() != null) {
				R0570cell17.setCellValue(record1.getR0570_non_interest().doubleValue());
				R0570cell17.setCellStyle(numberStyle);
			} else {
				R0570cell17.setCellValue("");
				R0570cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0580 - EXCEL ROW 67 ///////////
		row = sheet.getRow(66);
		if (row == null) {
			row = sheet.createRow(66);
		}

		// Column E: overdraft
		Cell R0580cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_overdraft() != null) {
				R0580cell4.setCellValue(record1.getR0580_overdraft().doubleValue());
				R0580cell4.setCellStyle(numberStyle);
			} else {
				R0580cell4.setCellValue("");
				R0580cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0580cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_0_7days() != null) {
				R0580cell5.setCellValue(record1.getR0580_0_7days().doubleValue());
				R0580cell5.setCellStyle(numberStyle);
			} else {
				R0580cell5.setCellValue("");
				R0580cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0580cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_8_14days() != null) {
				R0580cell6.setCellValue(record1.getR0580_8_14days().doubleValue());
				R0580cell6.setCellStyle(numberStyle);
			} else {
				R0580cell6.setCellValue("");
				R0580cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0580cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_15days_1months() != null) {
				R0580cell7.setCellValue(record1.getR0580_15days_1months().doubleValue());
				R0580cell7.setCellStyle(numberStyle);
			} else {
				R0580cell7.setCellValue("");
				R0580cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0580cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_1_2months() != null) {
				R0580cell8.setCellValue(record1.getR0580_1_2months().doubleValue());
				R0580cell8.setCellStyle(numberStyle);
			} else {
				R0580cell8.setCellValue("");
				R0580cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0580cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_2_3months() != null) {
				R0580cell9.setCellValue(record1.getR0580_2_3months().doubleValue());
				R0580cell9.setCellStyle(numberStyle);
			} else {
				R0580cell9.setCellValue("");
				R0580cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0580cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_3_6months() != null) {
				R0580cell10.setCellValue(record1.getR0580_3_6months().doubleValue());
				R0580cell10.setCellStyle(numberStyle);
			} else {
				R0580cell10.setCellValue("");
				R0580cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0580cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_6_12months() != null) {
				R0580cell11.setCellValue(record1.getR0580_6_12months().doubleValue());
				R0580cell11.setCellStyle(numberStyle);
			} else {
				R0580cell11.setCellValue("");
				R0580cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0580cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_1_2years() != null) {
				R0580cell12.setCellValue(record1.getR0580_1_2years().doubleValue());
				R0580cell12.setCellStyle(numberStyle);
			} else {
				R0580cell12.setCellValue("");
				R0580cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0580cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_2_3years() != null) {
				R0580cell13.setCellValue(record1.getR0580_2_3years().doubleValue());
				R0580cell13.setCellStyle(numberStyle);
			} else {
				R0580cell13.setCellValue("");
				R0580cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0580cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_3_4years() != null) {
				R0580cell14.setCellValue(record1.getR0580_3_4years().doubleValue());
				R0580cell14.setCellStyle(numberStyle);
			} else {
				R0580cell14.setCellValue("");
				R0580cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0580cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_4_5years() != null) {
				R0580cell15.setCellValue(record1.getR0580_4_5years().doubleValue());
				R0580cell15.setCellStyle(numberStyle);
			} else {
				R0580cell15.setCellValue("");
				R0580cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0580cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_5years() != null) {
				R0580cell16.setCellValue(record1.getR0580_5years().doubleValue());
				R0580cell16.setCellStyle(numberStyle);
			} else {
				R0580cell16.setCellValue("");
				R0580cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0580cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0580cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0580_non_interest() != null) {
				R0580cell17.setCellValue(record1.getR0580_non_interest().doubleValue());
				R0580cell17.setCellStyle(numberStyle);
			} else {
				R0580cell17.setCellValue("");
				R0580cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0590 - EXCEL ROW 68 ///////////
		row = sheet.getRow(67);
		if (row == null) {
			row = sheet.createRow(67);
		}

		// Column E: overdraft
		Cell R0590cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_overdraft() != null) {
				R0590cell4.setCellValue(record1.getR0590_overdraft().doubleValue());
				R0590cell4.setCellStyle(numberStyle);
			} else {
				R0590cell4.setCellValue("");
				R0590cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0590cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_0_7days() != null) {
				R0590cell5.setCellValue(record1.getR0590_0_7days().doubleValue());
				R0590cell5.setCellStyle(numberStyle);
			} else {
				R0590cell5.setCellValue("");
				R0590cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0590cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_8_14days() != null) {
				R0590cell6.setCellValue(record1.getR0590_8_14days().doubleValue());
				R0590cell6.setCellStyle(numberStyle);
			} else {
				R0590cell6.setCellValue("");
				R0590cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0590cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_15days_1months() != null) {
				R0590cell7.setCellValue(record1.getR0590_15days_1months().doubleValue());
				R0590cell7.setCellStyle(numberStyle);
			} else {
				R0590cell7.setCellValue("");
				R0590cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0590cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_1_2months() != null) {
				R0590cell8.setCellValue(record1.getR0590_1_2months().doubleValue());
				R0590cell8.setCellStyle(numberStyle);
			} else {
				R0590cell8.setCellValue("");
				R0590cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0590cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_2_3months() != null) {
				R0590cell9.setCellValue(record1.getR0590_2_3months().doubleValue());
				R0590cell9.setCellStyle(numberStyle);
			} else {
				R0590cell9.setCellValue("");
				R0590cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0590cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_3_6months() != null) {
				R0590cell10.setCellValue(record1.getR0590_3_6months().doubleValue());
				R0590cell10.setCellStyle(numberStyle);
			} else {
				R0590cell10.setCellValue("");
				R0590cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0590cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_6_12months() != null) {
				R0590cell11.setCellValue(record1.getR0590_6_12months().doubleValue());
				R0590cell11.setCellStyle(numberStyle);
			} else {
				R0590cell11.setCellValue("");
				R0590cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0590cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_1_2years() != null) {
				R0590cell12.setCellValue(record1.getR0590_1_2years().doubleValue());
				R0590cell12.setCellStyle(numberStyle);
			} else {
				R0590cell12.setCellValue("");
				R0590cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0590cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_2_3years() != null) {
				R0590cell13.setCellValue(record1.getR0590_2_3years().doubleValue());
				R0590cell13.setCellStyle(numberStyle);
			} else {
				R0590cell13.setCellValue("");
				R0590cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0590cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_3_4years() != null) {
				R0590cell14.setCellValue(record1.getR0590_3_4years().doubleValue());
				R0590cell14.setCellStyle(numberStyle);
			} else {
				R0590cell14.setCellValue("");
				R0590cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0590cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_4_5years() != null) {
				R0590cell15.setCellValue(record1.getR0590_4_5years().doubleValue());
				R0590cell15.setCellStyle(numberStyle);
			} else {
				R0590cell15.setCellValue("");
				R0590cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0590cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_5years() != null) {
				R0590cell16.setCellValue(record1.getR0590_5years().doubleValue());
				R0590cell16.setCellStyle(numberStyle);
			} else {
				R0590cell16.setCellValue("");
				R0590cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0590cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0590cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0590_non_interest() != null) {
				R0590cell17.setCellValue(record1.getR0590_non_interest().doubleValue());
				R0590cell17.setCellStyle(numberStyle);
			} else {
				R0590cell17.setCellValue("");
				R0590cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0600 - EXCEL ROW 69 ///////////
		row = sheet.getRow(68);
		if (row == null) {
			row = sheet.createRow(68);
		}

		// Column E: overdraft
		Cell R0600cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_overdraft() != null) {
				R0600cell4.setCellValue(record1.getR0600_overdraft().doubleValue());
				R0600cell4.setCellStyle(numberStyle);
			} else {
				R0600cell4.setCellValue("");
				R0600cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0600cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_0_7days() != null) {
				R0600cell5.setCellValue(record1.getR0600_0_7days().doubleValue());
				R0600cell5.setCellStyle(numberStyle);
			} else {
				R0600cell5.setCellValue("");
				R0600cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0600cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_8_14days() != null) {
				R0600cell6.setCellValue(record1.getR0600_8_14days().doubleValue());
				R0600cell6.setCellStyle(numberStyle);
			} else {
				R0600cell6.setCellValue("");
				R0600cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0600cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_15days_1months() != null) {
				R0600cell7.setCellValue(record1.getR0600_15days_1months().doubleValue());
				R0600cell7.setCellStyle(numberStyle);
			} else {
				R0600cell7.setCellValue("");
				R0600cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0600cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_1_2months() != null) {
				R0600cell8.setCellValue(record1.getR0600_1_2months().doubleValue());
				R0600cell8.setCellStyle(numberStyle);
			} else {
				R0600cell8.setCellValue("");
				R0600cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0600cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_2_3months() != null) {
				R0600cell9.setCellValue(record1.getR0600_2_3months().doubleValue());
				R0600cell9.setCellStyle(numberStyle);
			} else {
				R0600cell9.setCellValue("");
				R0600cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0600cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_3_6months() != null) {
				R0600cell10.setCellValue(record1.getR0600_3_6months().doubleValue());
				R0600cell10.setCellStyle(numberStyle);
			} else {
				R0600cell10.setCellValue("");
				R0600cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0600cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_6_12months() != null) {
				R0600cell11.setCellValue(record1.getR0600_6_12months().doubleValue());
				R0600cell11.setCellStyle(numberStyle);
			} else {
				R0600cell11.setCellValue("");
				R0600cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0600cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_1_2years() != null) {
				R0600cell12.setCellValue(record1.getR0600_1_2years().doubleValue());
				R0600cell12.setCellStyle(numberStyle);
			} else {
				R0600cell12.setCellValue("");
				R0600cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0600cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_2_3years() != null) {
				R0600cell13.setCellValue(record1.getR0600_2_3years().doubleValue());
				R0600cell13.setCellStyle(numberStyle);
			} else {
				R0600cell13.setCellValue("");
				R0600cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0600cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_3_4years() != null) {
				R0600cell14.setCellValue(record1.getR0600_3_4years().doubleValue());
				R0600cell14.setCellStyle(numberStyle);
			} else {
				R0600cell14.setCellValue("");
				R0600cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0600cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_4_5years() != null) {
				R0600cell15.setCellValue(record1.getR0600_4_5years().doubleValue());
				R0600cell15.setCellStyle(numberStyle);
			} else {
				R0600cell15.setCellValue("");
				R0600cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0600cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_5years() != null) {
				R0600cell16.setCellValue(record1.getR0600_5years().doubleValue());
				R0600cell16.setCellStyle(numberStyle);
			} else {
				R0600cell16.setCellValue("");
				R0600cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0600cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0600cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0600_non_interest() != null) {
				R0600cell17.setCellValue(record1.getR0600_non_interest().doubleValue());
				R0600cell17.setCellStyle(numberStyle);
			} else {
				R0600cell17.setCellValue("");
				R0600cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0610 - EXCEL ROW 70 ///////////
		row = sheet.getRow(69);
		if (row == null) {
			row = sheet.createRow(69);
		}

		// Column E: overdraft
		Cell R0610cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_overdraft() != null) {
				R0610cell4.setCellValue(record1.getR0610_overdraft().doubleValue());
				R0610cell4.setCellStyle(numberStyle);
			} else {
				R0610cell4.setCellValue("");
				R0610cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0610cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_0_7days() != null) {
				R0610cell5.setCellValue(record1.getR0610_0_7days().doubleValue());
				R0610cell5.setCellStyle(numberStyle);
			} else {
				R0610cell5.setCellValue("");
				R0610cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0610cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_8_14days() != null) {
				R0610cell6.setCellValue(record1.getR0610_8_14days().doubleValue());
				R0610cell6.setCellStyle(numberStyle);
			} else {
				R0610cell6.setCellValue("");
				R0610cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0610cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_15days_1months() != null) {
				R0610cell7.setCellValue(record1.getR0610_15days_1months().doubleValue());
				R0610cell7.setCellStyle(numberStyle);
			} else {
				R0610cell7.setCellValue("");
				R0610cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0610cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_1_2months() != null) {
				R0610cell8.setCellValue(record1.getR0610_1_2months().doubleValue());
				R0610cell8.setCellStyle(numberStyle);
			} else {
				R0610cell8.setCellValue("");
				R0610cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0610cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_2_3months() != null) {
				R0610cell9.setCellValue(record1.getR0610_2_3months().doubleValue());
				R0610cell9.setCellStyle(numberStyle);
			} else {
				R0610cell9.setCellValue("");
				R0610cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0610cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_3_6months() != null) {
				R0610cell10.setCellValue(record1.getR0610_3_6months().doubleValue());
				R0610cell10.setCellStyle(numberStyle);
			} else {
				R0610cell10.setCellValue("");
				R0610cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0610cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_6_12months() != null) {
				R0610cell11.setCellValue(record1.getR0610_6_12months().doubleValue());
				R0610cell11.setCellStyle(numberStyle);
			} else {
				R0610cell11.setCellValue("");
				R0610cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0610cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_1_2years() != null) {
				R0610cell12.setCellValue(record1.getR0610_1_2years().doubleValue());
				R0610cell12.setCellStyle(numberStyle);
			} else {
				R0610cell12.setCellValue("");
				R0610cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0610cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_2_3years() != null) {
				R0610cell13.setCellValue(record1.getR0610_2_3years().doubleValue());
				R0610cell13.setCellStyle(numberStyle);
			} else {
				R0610cell13.setCellValue("");
				R0610cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0610cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_3_4years() != null) {
				R0610cell14.setCellValue(record1.getR0610_3_4years().doubleValue());
				R0610cell14.setCellStyle(numberStyle);
			} else {
				R0610cell14.setCellValue("");
				R0610cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0610cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_4_5years() != null) {
				R0610cell15.setCellValue(record1.getR0610_4_5years().doubleValue());
				R0610cell15.setCellStyle(numberStyle);
			} else {
				R0610cell15.setCellValue("");
				R0610cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0610cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_5years() != null) {
				R0610cell16.setCellValue(record1.getR0610_5years().doubleValue());
				R0610cell16.setCellStyle(numberStyle);
			} else {
				R0610cell16.setCellValue("");
				R0610cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0610cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0610cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0610_non_interest() != null) {
				R0610cell17.setCellValue(record1.getR0610_non_interest().doubleValue());
				R0610cell17.setCellStyle(numberStyle);
			} else {
				R0610cell17.setCellValue("");
				R0610cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0620 - EXCEL ROW 71 ///////////
		row = sheet.getRow(70);
		if (row == null) {
			row = sheet.createRow(70);
		}

		// Column E: overdraft
		Cell R0620cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_overdraft() != null) {
				R0620cell4.setCellValue(record1.getR0620_overdraft().doubleValue());
				R0620cell4.setCellStyle(numberStyle);
			} else {
				R0620cell4.setCellValue("");
				R0620cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0620cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_0_7days() != null) {
				R0620cell5.setCellValue(record1.getR0620_0_7days().doubleValue());
				R0620cell5.setCellStyle(numberStyle);
			} else {
				R0620cell5.setCellValue("");
				R0620cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0620cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_8_14days() != null) {
				R0620cell6.setCellValue(record1.getR0620_8_14days().doubleValue());
				R0620cell6.setCellStyle(numberStyle);
			} else {
				R0620cell6.setCellValue("");
				R0620cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0620cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_15days_1months() != null) {
				R0620cell7.setCellValue(record1.getR0620_15days_1months().doubleValue());
				R0620cell7.setCellStyle(numberStyle);
			} else {
				R0620cell7.setCellValue("");
				R0620cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0620cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_1_2months() != null) {
				R0620cell8.setCellValue(record1.getR0620_1_2months().doubleValue());
				R0620cell8.setCellStyle(numberStyle);
			} else {
				R0620cell8.setCellValue("");
				R0620cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0620cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_2_3months() != null) {
				R0620cell9.setCellValue(record1.getR0620_2_3months().doubleValue());
				R0620cell9.setCellStyle(numberStyle);
			} else {
				R0620cell9.setCellValue("");
				R0620cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0620cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_3_6months() != null) {
				R0620cell10.setCellValue(record1.getR0620_3_6months().doubleValue());
				R0620cell10.setCellStyle(numberStyle);
			} else {
				R0620cell10.setCellValue("");
				R0620cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0620cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_6_12months() != null) {
				R0620cell11.setCellValue(record1.getR0620_6_12months().doubleValue());
				R0620cell11.setCellStyle(numberStyle);
			} else {
				R0620cell11.setCellValue("");
				R0620cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0620cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_1_2years() != null) {
				R0620cell12.setCellValue(record1.getR0620_1_2years().doubleValue());
				R0620cell12.setCellStyle(numberStyle);
			} else {
				R0620cell12.setCellValue("");
				R0620cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0620cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_2_3years() != null) {
				R0620cell13.setCellValue(record1.getR0620_2_3years().doubleValue());
				R0620cell13.setCellStyle(numberStyle);
			} else {
				R0620cell13.setCellValue("");
				R0620cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0620cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_3_4years() != null) {
				R0620cell14.setCellValue(record1.getR0620_3_4years().doubleValue());
				R0620cell14.setCellStyle(numberStyle);
			} else {
				R0620cell14.setCellValue("");
				R0620cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0620cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_4_5years() != null) {
				R0620cell15.setCellValue(record1.getR0620_4_5years().doubleValue());
				R0620cell15.setCellStyle(numberStyle);
			} else {
				R0620cell15.setCellValue("");
				R0620cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0620cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_5years() != null) {
				R0620cell16.setCellValue(record1.getR0620_5years().doubleValue());
				R0620cell16.setCellStyle(numberStyle);
			} else {
				R0620cell16.setCellValue("");
				R0620cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0620cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0620cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0620_non_interest() != null) {
				R0620cell17.setCellValue(record1.getR0620_non_interest().doubleValue());
				R0620cell17.setCellStyle(numberStyle);
			} else {
				R0620cell17.setCellValue("");
				R0620cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0630 - EXCEL ROW 72 ///////////
		row = sheet.getRow(71);
		if (row == null) {
			row = sheet.createRow(71);
		}

		// Column E: overdraft
		Cell R0630cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_overdraft() != null) {
				R0630cell4.setCellValue(record1.getR0630_overdraft().doubleValue());
				R0630cell4.setCellStyle(numberStyle);
			} else {
				R0630cell4.setCellValue("");
				R0630cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0630cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_0_7days() != null) {
				R0630cell5.setCellValue(record1.getR0630_0_7days().doubleValue());
				R0630cell5.setCellStyle(numberStyle);
			} else {
				R0630cell5.setCellValue("");
				R0630cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0630cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_8_14days() != null) {
				R0630cell6.setCellValue(record1.getR0630_8_14days().doubleValue());
				R0630cell6.setCellStyle(numberStyle);
			} else {
				R0630cell6.setCellValue("");
				R0630cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0630cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_15days_1months() != null) {
				R0630cell7.setCellValue(record1.getR0630_15days_1months().doubleValue());
				R0630cell7.setCellStyle(numberStyle);
			} else {
				R0630cell7.setCellValue("");
				R0630cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0630cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_1_2months() != null) {
				R0630cell8.setCellValue(record1.getR0630_1_2months().doubleValue());
				R0630cell8.setCellStyle(numberStyle);
			} else {
				R0630cell8.setCellValue("");
				R0630cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0630cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_2_3months() != null) {
				R0630cell9.setCellValue(record1.getR0630_2_3months().doubleValue());
				R0630cell9.setCellStyle(numberStyle);
			} else {
				R0630cell9.setCellValue("");
				R0630cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0630cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_3_6months() != null) {
				R0630cell10.setCellValue(record1.getR0630_3_6months().doubleValue());
				R0630cell10.setCellStyle(numberStyle);
			} else {
				R0630cell10.setCellValue("");
				R0630cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0630cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_6_12months() != null) {
				R0630cell11.setCellValue(record1.getR0630_6_12months().doubleValue());
				R0630cell11.setCellStyle(numberStyle);
			} else {
				R0630cell11.setCellValue("");
				R0630cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0630cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_1_2years() != null) {
				R0630cell12.setCellValue(record1.getR0630_1_2years().doubleValue());
				R0630cell12.setCellStyle(numberStyle);
			} else {
				R0630cell12.setCellValue("");
				R0630cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0630cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_2_3years() != null) {
				R0630cell13.setCellValue(record1.getR0630_2_3years().doubleValue());
				R0630cell13.setCellStyle(numberStyle);
			} else {
				R0630cell13.setCellValue("");
				R0630cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0630cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_3_4years() != null) {
				R0630cell14.setCellValue(record1.getR0630_3_4years().doubleValue());
				R0630cell14.setCellStyle(numberStyle);
			} else {
				R0630cell14.setCellValue("");
				R0630cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0630cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_4_5years() != null) {
				R0630cell15.setCellValue(record1.getR0630_4_5years().doubleValue());
				R0630cell15.setCellStyle(numberStyle);
			} else {
				R0630cell15.setCellValue("");
				R0630cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0630cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_5years() != null) {
				R0630cell16.setCellValue(record1.getR0630_5years().doubleValue());
				R0630cell16.setCellStyle(numberStyle);
			} else {
				R0630cell16.setCellValue("");
				R0630cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0630cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0630cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0630_non_interest() != null) {
				R0630cell17.setCellValue(record1.getR0630_non_interest().doubleValue());
				R0630cell17.setCellStyle(numberStyle);
			} else {
				R0630cell17.setCellValue("");
				R0630cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0640 - EXCEL ROW 73 ///////////
		row = sheet.getRow(72);
		if (row == null) {
			row = sheet.createRow(72);
		}

		// Column E: overdraft
		Cell R0640cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_overdraft() != null) {
				R0640cell4.setCellValue(record1.getR0640_overdraft().doubleValue());
				R0640cell4.setCellStyle(numberStyle);
			} else {
				R0640cell4.setCellValue("");
				R0640cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0640cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_0_7days() != null) {
				R0640cell5.setCellValue(record1.getR0640_0_7days().doubleValue());
				R0640cell5.setCellStyle(numberStyle);
			} else {
				R0640cell5.setCellValue("");
				R0640cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0640cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_8_14days() != null) {
				R0640cell6.setCellValue(record1.getR0640_8_14days().doubleValue());
				R0640cell6.setCellStyle(numberStyle);
			} else {
				R0640cell6.setCellValue("");
				R0640cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0640cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_15days_1months() != null) {
				R0640cell7.setCellValue(record1.getR0640_15days_1months().doubleValue());
				R0640cell7.setCellStyle(numberStyle);
			} else {
				R0640cell7.setCellValue("");
				R0640cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0640cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_1_2months() != null) {
				R0640cell8.setCellValue(record1.getR0640_1_2months().doubleValue());
				R0640cell8.setCellStyle(numberStyle);
			} else {
				R0640cell8.setCellValue("");
				R0640cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0640cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_2_3months() != null) {
				R0640cell9.setCellValue(record1.getR0640_2_3months().doubleValue());
				R0640cell9.setCellStyle(numberStyle);
			} else {
				R0640cell9.setCellValue("");
				R0640cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0640cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_3_6months() != null) {
				R0640cell10.setCellValue(record1.getR0640_3_6months().doubleValue());
				R0640cell10.setCellStyle(numberStyle);
			} else {
				R0640cell10.setCellValue("");
				R0640cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0640cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_6_12months() != null) {
				R0640cell11.setCellValue(record1.getR0640_6_12months().doubleValue());
				R0640cell11.setCellStyle(numberStyle);
			} else {
				R0640cell11.setCellValue("");
				R0640cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0640cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_1_2years() != null) {
				R0640cell12.setCellValue(record1.getR0640_1_2years().doubleValue());
				R0640cell12.setCellStyle(numberStyle);
			} else {
				R0640cell12.setCellValue("");
				R0640cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0640cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_2_3years() != null) {
				R0640cell13.setCellValue(record1.getR0640_2_3years().doubleValue());
				R0640cell13.setCellStyle(numberStyle);
			} else {
				R0640cell13.setCellValue("");
				R0640cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0640cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_3_4years() != null) {
				R0640cell14.setCellValue(record1.getR0640_3_4years().doubleValue());
				R0640cell14.setCellStyle(numberStyle);
			} else {
				R0640cell14.setCellValue("");
				R0640cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0640cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_4_5years() != null) {
				R0640cell15.setCellValue(record1.getR0640_4_5years().doubleValue());
				R0640cell15.setCellStyle(numberStyle);
			} else {
				R0640cell15.setCellValue("");
				R0640cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0640cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_5years() != null) {
				R0640cell16.setCellValue(record1.getR0640_5years().doubleValue());
				R0640cell16.setCellStyle(numberStyle);
			} else {
				R0640cell16.setCellValue("");
				R0640cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0640cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0640cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0640_non_interest() != null) {
				R0640cell17.setCellValue(record1.getR0640_non_interest().doubleValue());
				R0640cell17.setCellStyle(numberStyle);
			} else {
				R0640cell17.setCellValue("");
				R0640cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0650 - EXCEL ROW 74 ///////////
		row = sheet.getRow(73);
		if (row == null) {
			row = sheet.createRow(73);
		}

		// Column E: overdraft
		Cell R0650cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_overdraft() != null) {
				R0650cell4.setCellValue(record1.getR0650_overdraft().doubleValue());
				R0650cell4.setCellStyle(numberStyle);
			} else {
				R0650cell4.setCellValue("");
				R0650cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0650cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_0_7days() != null) {
				R0650cell5.setCellValue(record1.getR0650_0_7days().doubleValue());
				R0650cell5.setCellStyle(numberStyle);
			} else {
				R0650cell5.setCellValue("");
				R0650cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0650cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_8_14days() != null) {
				R0650cell6.setCellValue(record1.getR0650_8_14days().doubleValue());
				R0650cell6.setCellStyle(numberStyle);
			} else {
				R0650cell6.setCellValue("");
				R0650cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0650cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_15days_1months() != null) {
				R0650cell7.setCellValue(record1.getR0650_15days_1months().doubleValue());
				R0650cell7.setCellStyle(numberStyle);
			} else {
				R0650cell7.setCellValue("");
				R0650cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0650cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_1_2months() != null) {
				R0650cell8.setCellValue(record1.getR0650_1_2months().doubleValue());
				R0650cell8.setCellStyle(numberStyle);
			} else {
				R0650cell8.setCellValue("");
				R0650cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0650cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_2_3months() != null) {
				R0650cell9.setCellValue(record1.getR0650_2_3months().doubleValue());
				R0650cell9.setCellStyle(numberStyle);
			} else {
				R0650cell9.setCellValue("");
				R0650cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0650cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_3_6months() != null) {
				R0650cell10.setCellValue(record1.getR0650_3_6months().doubleValue());
				R0650cell10.setCellStyle(numberStyle);
			} else {
				R0650cell10.setCellValue("");
				R0650cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0650cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_6_12months() != null) {
				R0650cell11.setCellValue(record1.getR0650_6_12months().doubleValue());
				R0650cell11.setCellStyle(numberStyle);
			} else {
				R0650cell11.setCellValue("");
				R0650cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0650cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_1_2years() != null) {
				R0650cell12.setCellValue(record1.getR0650_1_2years().doubleValue());
				R0650cell12.setCellStyle(numberStyle);
			} else {
				R0650cell12.setCellValue("");
				R0650cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0650cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_2_3years() != null) {
				R0650cell13.setCellValue(record1.getR0650_2_3years().doubleValue());
				R0650cell13.setCellStyle(numberStyle);
			} else {
				R0650cell13.setCellValue("");
				R0650cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0650cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_3_4years() != null) {
				R0650cell14.setCellValue(record1.getR0650_3_4years().doubleValue());
				R0650cell14.setCellStyle(numberStyle);
			} else {
				R0650cell14.setCellValue("");
				R0650cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0650cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_4_5years() != null) {
				R0650cell15.setCellValue(record1.getR0650_4_5years().doubleValue());
				R0650cell15.setCellStyle(numberStyle);
			} else {
				R0650cell15.setCellValue("");
				R0650cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0650cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_5years() != null) {
				R0650cell16.setCellValue(record1.getR0650_5years().doubleValue());
				R0650cell16.setCellStyle(numberStyle);
			} else {
				R0650cell16.setCellValue("");
				R0650cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0650cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0650cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0650_non_interest() != null) {
				R0650cell17.setCellValue(record1.getR0650_non_interest().doubleValue());
				R0650cell17.setCellStyle(numberStyle);
			} else {
				R0650cell17.setCellValue("");
				R0650cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0660 - EXCEL ROW 75 ///////////
		row = sheet.getRow(74);
		if (row == null) {
			row = sheet.createRow(74);
		}

		// Column E: overdraft
		Cell R0660cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_overdraft() != null) {
				R0660cell4.setCellValue(record1.getR0660_overdraft().doubleValue());
				R0660cell4.setCellStyle(numberStyle);
			} else {
				R0660cell4.setCellValue("");
				R0660cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0660cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_0_7days() != null) {
				R0660cell5.setCellValue(record1.getR0660_0_7days().doubleValue());
				R0660cell5.setCellStyle(numberStyle);
			} else {
				R0660cell5.setCellValue("");
				R0660cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0660cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_8_14days() != null) {
				R0660cell6.setCellValue(record1.getR0660_8_14days().doubleValue());
				R0660cell6.setCellStyle(numberStyle);
			} else {
				R0660cell6.setCellValue("");
				R0660cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0660cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_15days_1months() != null) {
				R0660cell7.setCellValue(record1.getR0660_15days_1months().doubleValue());
				R0660cell7.setCellStyle(numberStyle);
			} else {
				R0660cell7.setCellValue("");
				R0660cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0660cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_1_2months() != null) {
				R0660cell8.setCellValue(record1.getR0660_1_2months().doubleValue());
				R0660cell8.setCellStyle(numberStyle);
			} else {
				R0660cell8.setCellValue("");
				R0660cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0660cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_2_3months() != null) {
				R0660cell9.setCellValue(record1.getR0660_2_3months().doubleValue());
				R0660cell9.setCellStyle(numberStyle);
			} else {
				R0660cell9.setCellValue("");
				R0660cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0660cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_3_6months() != null) {
				R0660cell10.setCellValue(record1.getR0660_3_6months().doubleValue());
				R0660cell10.setCellStyle(numberStyle);
			} else {
				R0660cell10.setCellValue("");
				R0660cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0660cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_6_12months() != null) {
				R0660cell11.setCellValue(record1.getR0660_6_12months().doubleValue());
				R0660cell11.setCellStyle(numberStyle);
			} else {
				R0660cell11.setCellValue("");
				R0660cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0660cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_1_2years() != null) {
				R0660cell12.setCellValue(record1.getR0660_1_2years().doubleValue());
				R0660cell12.setCellStyle(numberStyle);
			} else {
				R0660cell12.setCellValue("");
				R0660cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0660cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_2_3years() != null) {
				R0660cell13.setCellValue(record1.getR0660_2_3years().doubleValue());
				R0660cell13.setCellStyle(numberStyle);
			} else {
				R0660cell13.setCellValue("");
				R0660cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0660cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_3_4years() != null) {
				R0660cell14.setCellValue(record1.getR0660_3_4years().doubleValue());
				R0660cell14.setCellStyle(numberStyle);
			} else {
				R0660cell14.setCellValue("");
				R0660cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0660cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_4_5years() != null) {
				R0660cell15.setCellValue(record1.getR0660_4_5years().doubleValue());
				R0660cell15.setCellStyle(numberStyle);
			} else {
				R0660cell15.setCellValue("");
				R0660cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0660cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_5years() != null) {
				R0660cell16.setCellValue(record1.getR0660_5years().doubleValue());
				R0660cell16.setCellStyle(numberStyle);
			} else {
				R0660cell16.setCellValue("");
				R0660cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0660cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0660cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0660_non_interest() != null) {
				R0660cell17.setCellValue(record1.getR0660_non_interest().doubleValue());
				R0660cell17.setCellStyle(numberStyle);
			} else {
				R0660cell17.setCellValue("");
				R0660cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0670 - EXCEL ROW 76 ///////////
		row = sheet.getRow(75);
		if (row == null) {
			row = sheet.createRow(75);
		}

		// Column E: overdraft
		Cell R0670cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_overdraft() != null) {
				R0670cell4.setCellValue(record1.getR0670_overdraft().doubleValue());
				R0670cell4.setCellStyle(numberStyle);
			} else {
				R0670cell4.setCellValue("");
				R0670cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0670cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_0_7days() != null) {
				R0670cell5.setCellValue(record1.getR0670_0_7days().doubleValue());
				R0670cell5.setCellStyle(numberStyle);
			} else {
				R0670cell5.setCellValue("");
				R0670cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0670cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_8_14days() != null) {
				R0670cell6.setCellValue(record1.getR0670_8_14days().doubleValue());
				R0670cell6.setCellStyle(numberStyle);
			} else {
				R0670cell6.setCellValue("");
				R0670cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0670cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_15days_1months() != null) {
				R0670cell7.setCellValue(record1.getR0670_15days_1months().doubleValue());
				R0670cell7.setCellStyle(numberStyle);
			} else {
				R0670cell7.setCellValue("");
				R0670cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0670cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_1_2months() != null) {
				R0670cell8.setCellValue(record1.getR0670_1_2months().doubleValue());
				R0670cell8.setCellStyle(numberStyle);
			} else {
				R0670cell8.setCellValue("");
				R0670cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0670cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_2_3months() != null) {
				R0670cell9.setCellValue(record1.getR0670_2_3months().doubleValue());
				R0670cell9.setCellStyle(numberStyle);
			} else {
				R0670cell9.setCellValue("");
				R0670cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0670cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_3_6months() != null) {
				R0670cell10.setCellValue(record1.getR0670_3_6months().doubleValue());
				R0670cell10.setCellStyle(numberStyle);
			} else {
				R0670cell10.setCellValue("");
				R0670cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0670cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_6_12months() != null) {
				R0670cell11.setCellValue(record1.getR0670_6_12months().doubleValue());
				R0670cell11.setCellStyle(numberStyle);
			} else {
				R0670cell11.setCellValue("");
				R0670cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0670cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_1_2years() != null) {
				R0670cell12.setCellValue(record1.getR0670_1_2years().doubleValue());
				R0670cell12.setCellStyle(numberStyle);
			} else {
				R0670cell12.setCellValue("");
				R0670cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0670cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_2_3years() != null) {
				R0670cell13.setCellValue(record1.getR0670_2_3years().doubleValue());
				R0670cell13.setCellStyle(numberStyle);
			} else {
				R0670cell13.setCellValue("");
				R0670cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0670cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_3_4years() != null) {
				R0670cell14.setCellValue(record1.getR0670_3_4years().doubleValue());
				R0670cell14.setCellStyle(numberStyle);
			} else {
				R0670cell14.setCellValue("");
				R0670cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0670cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_4_5years() != null) {
				R0670cell15.setCellValue(record1.getR0670_4_5years().doubleValue());
				R0670cell15.setCellStyle(numberStyle);
			} else {
				R0670cell15.setCellValue("");
				R0670cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0670cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_5years() != null) {
				R0670cell16.setCellValue(record1.getR0670_5years().doubleValue());
				R0670cell16.setCellStyle(numberStyle);
			} else {
				R0670cell16.setCellValue("");
				R0670cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0670cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0670cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0670_non_interest() != null) {
				R0670cell17.setCellValue(record1.getR0670_non_interest().doubleValue());
				R0670cell17.setCellStyle(numberStyle);
			} else {
				R0670cell17.setCellValue("");
				R0670cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0680 - EXCEL ROW 77 ///////////
		row = sheet.getRow(76);
		if (row == null) {
			row = sheet.createRow(76);
		}

		// Column E: overdraft
		Cell R0680cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_overdraft() != null) {
				R0680cell4.setCellValue(record1.getR0680_overdraft().doubleValue());
				R0680cell4.setCellStyle(numberStyle);
			} else {
				R0680cell4.setCellValue("");
				R0680cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0680cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_0_7days() != null) {
				R0680cell5.setCellValue(record1.getR0680_0_7days().doubleValue());
				R0680cell5.setCellStyle(numberStyle);
			} else {
				R0680cell5.setCellValue("");
				R0680cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0680cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_8_14days() != null) {
				R0680cell6.setCellValue(record1.getR0680_8_14days().doubleValue());
				R0680cell6.setCellStyle(numberStyle);
			} else {
				R0680cell6.setCellValue("");
				R0680cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0680cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_15days_1months() != null) {
				R0680cell7.setCellValue(record1.getR0680_15days_1months().doubleValue());
				R0680cell7.setCellStyle(numberStyle);
			} else {
				R0680cell7.setCellValue("");
				R0680cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0680cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_1_2months() != null) {
				R0680cell8.setCellValue(record1.getR0680_1_2months().doubleValue());
				R0680cell8.setCellStyle(numberStyle);
			} else {
				R0680cell8.setCellValue("");
				R0680cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0680cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_2_3months() != null) {
				R0680cell9.setCellValue(record1.getR0680_2_3months().doubleValue());
				R0680cell9.setCellStyle(numberStyle);
			} else {
				R0680cell9.setCellValue("");
				R0680cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0680cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_3_6months() != null) {
				R0680cell10.setCellValue(record1.getR0680_3_6months().doubleValue());
				R0680cell10.setCellStyle(numberStyle);
			} else {
				R0680cell10.setCellValue("");
				R0680cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0680cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_6_12months() != null) {
				R0680cell11.setCellValue(record1.getR0680_6_12months().doubleValue());
				R0680cell11.setCellStyle(numberStyle);
			} else {
				R0680cell11.setCellValue("");
				R0680cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0680cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_1_2years() != null) {
				R0680cell12.setCellValue(record1.getR0680_1_2years().doubleValue());
				R0680cell12.setCellStyle(numberStyle);
			} else {
				R0680cell12.setCellValue("");
				R0680cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0680cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_2_3years() != null) {
				R0680cell13.setCellValue(record1.getR0680_2_3years().doubleValue());
				R0680cell13.setCellStyle(numberStyle);
			} else {
				R0680cell13.setCellValue("");
				R0680cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0680cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_3_4years() != null) {
				R0680cell14.setCellValue(record1.getR0680_3_4years().doubleValue());
				R0680cell14.setCellStyle(numberStyle);
			} else {
				R0680cell14.setCellValue("");
				R0680cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0680cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_4_5years() != null) {
				R0680cell15.setCellValue(record1.getR0680_4_5years().doubleValue());
				R0680cell15.setCellStyle(numberStyle);
			} else {
				R0680cell15.setCellValue("");
				R0680cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0680cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_5years() != null) {
				R0680cell16.setCellValue(record1.getR0680_5years().doubleValue());
				R0680cell16.setCellStyle(numberStyle);
			} else {
				R0680cell16.setCellValue("");
				R0680cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0680cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0680cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0680_non_interest() != null) {
				R0680cell17.setCellValue(record1.getR0680_non_interest().doubleValue());
				R0680cell17.setCellStyle(numberStyle);
			} else {
				R0680cell17.setCellValue("");
				R0680cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0690 - EXCEL ROW 78 ///////////
		row = sheet.getRow(77);
		if (row == null) {
			row = sheet.createRow(77);
		}

		// Column E: overdraft
		Cell R0690cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_overdraft() != null) {
				R0690cell4.setCellValue(record1.getR0690_overdraft().doubleValue());
				R0690cell4.setCellStyle(numberStyle);
			} else {
				R0690cell4.setCellValue("");
				R0690cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0690cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_0_7days() != null) {
				R0690cell5.setCellValue(record1.getR0690_0_7days().doubleValue());
				R0690cell5.setCellStyle(numberStyle);
			} else {
				R0690cell5.setCellValue("");
				R0690cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0690cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_8_14days() != null) {
				R0690cell6.setCellValue(record1.getR0690_8_14days().doubleValue());
				R0690cell6.setCellStyle(numberStyle);
			} else {
				R0690cell6.setCellValue("");
				R0690cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0690cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_15days_1months() != null) {
				R0690cell7.setCellValue(record1.getR0690_15days_1months().doubleValue());
				R0690cell7.setCellStyle(numberStyle);
			} else {
				R0690cell7.setCellValue("");
				R0690cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0690cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_1_2months() != null) {
				R0690cell8.setCellValue(record1.getR0690_1_2months().doubleValue());
				R0690cell8.setCellStyle(numberStyle);
			} else {
				R0690cell8.setCellValue("");
				R0690cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0690cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_2_3months() != null) {
				R0690cell9.setCellValue(record1.getR0690_2_3months().doubleValue());
				R0690cell9.setCellStyle(numberStyle);
			} else {
				R0690cell9.setCellValue("");
				R0690cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0690cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_3_6months() != null) {
				R0690cell10.setCellValue(record1.getR0690_3_6months().doubleValue());
				R0690cell10.setCellStyle(numberStyle);
			} else {
				R0690cell10.setCellValue("");
				R0690cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0690cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_6_12months() != null) {
				R0690cell11.setCellValue(record1.getR0690_6_12months().doubleValue());
				R0690cell11.setCellStyle(numberStyle);
			} else {
				R0690cell11.setCellValue("");
				R0690cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0690cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_1_2years() != null) {
				R0690cell12.setCellValue(record1.getR0690_1_2years().doubleValue());
				R0690cell12.setCellStyle(numberStyle);
			} else {
				R0690cell12.setCellValue("");
				R0690cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0690cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_2_3years() != null) {
				R0690cell13.setCellValue(record1.getR0690_2_3years().doubleValue());
				R0690cell13.setCellStyle(numberStyle);
			} else {
				R0690cell13.setCellValue("");
				R0690cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0690cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_3_4years() != null) {
				R0690cell14.setCellValue(record1.getR0690_3_4years().doubleValue());
				R0690cell14.setCellStyle(numberStyle);
			} else {
				R0690cell14.setCellValue("");
				R0690cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0690cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_4_5years() != null) {
				R0690cell15.setCellValue(record1.getR0690_4_5years().doubleValue());
				R0690cell15.setCellStyle(numberStyle);
			} else {
				R0690cell15.setCellValue("");
				R0690cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0690cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_5years() != null) {
				R0690cell16.setCellValue(record1.getR0690_5years().doubleValue());
				R0690cell16.setCellStyle(numberStyle);
			} else {
				R0690cell16.setCellValue("");
				R0690cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0690cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0690cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0690_non_interest() != null) {
				R0690cell17.setCellValue(record1.getR0690_non_interest().doubleValue());
				R0690cell17.setCellStyle(numberStyle);
			} else {
				R0690cell17.setCellValue("");
				R0690cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0700 - EXCEL ROW 79 ///////////
		row = sheet.getRow(78);
		if (row == null) {
			row = sheet.createRow(78);
		}

		// Column E: overdraft
		Cell R0700cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_overdraft() != null) {
				R0700cell4.setCellValue(record1.getR0700_overdraft().doubleValue());
				R0700cell4.setCellStyle(numberStyle);
			} else {
				R0700cell4.setCellValue("");
				R0700cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0700cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_0_7days() != null) {
				R0700cell5.setCellValue(record1.getR0700_0_7days().doubleValue());
				R0700cell5.setCellStyle(numberStyle);
			} else {
				R0700cell5.setCellValue("");
				R0700cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0700cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_8_14days() != null) {
				R0700cell6.setCellValue(record1.getR0700_8_14days().doubleValue());
				R0700cell6.setCellStyle(numberStyle);
			} else {
				R0700cell6.setCellValue("");
				R0700cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0700cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_15days_1months() != null) {
				R0700cell7.setCellValue(record1.getR0700_15days_1months().doubleValue());
				R0700cell7.setCellStyle(numberStyle);
			} else {
				R0700cell7.setCellValue("");
				R0700cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0700cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_1_2months() != null) {
				R0700cell8.setCellValue(record1.getR0700_1_2months().doubleValue());
				R0700cell8.setCellStyle(numberStyle);
			} else {
				R0700cell8.setCellValue("");
				R0700cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0700cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_2_3months() != null) {
				R0700cell9.setCellValue(record1.getR0700_2_3months().doubleValue());
				R0700cell9.setCellStyle(numberStyle);
			} else {
				R0700cell9.setCellValue("");
				R0700cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0700cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_3_6months() != null) {
				R0700cell10.setCellValue(record1.getR0700_3_6months().doubleValue());
				R0700cell10.setCellStyle(numberStyle);
			} else {
				R0700cell10.setCellValue("");
				R0700cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0700cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_6_12months() != null) {
				R0700cell11.setCellValue(record1.getR0700_6_12months().doubleValue());
				R0700cell11.setCellStyle(numberStyle);
			} else {
				R0700cell11.setCellValue("");
				R0700cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0700cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_1_2years() != null) {
				R0700cell12.setCellValue(record1.getR0700_1_2years().doubleValue());
				R0700cell12.setCellStyle(numberStyle);
			} else {
				R0700cell12.setCellValue("");
				R0700cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0700cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_2_3years() != null) {
				R0700cell13.setCellValue(record1.getR0700_2_3years().doubleValue());
				R0700cell13.setCellStyle(numberStyle);
			} else {
				R0700cell13.setCellValue("");
				R0700cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0700cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_3_4years() != null) {
				R0700cell14.setCellValue(record1.getR0700_3_4years().doubleValue());
				R0700cell14.setCellStyle(numberStyle);
			} else {
				R0700cell14.setCellValue("");
				R0700cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0700cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_4_5years() != null) {
				R0700cell15.setCellValue(record1.getR0700_4_5years().doubleValue());
				R0700cell15.setCellStyle(numberStyle);
			} else {
				R0700cell15.setCellValue("");
				R0700cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0700cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_5years() != null) {
				R0700cell16.setCellValue(record1.getR0700_5years().doubleValue());
				R0700cell16.setCellStyle(numberStyle);
			} else {
				R0700cell16.setCellValue("");
				R0700cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0700cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0700cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0700_non_interest() != null) {
				R0700cell17.setCellValue(record1.getR0700_non_interest().doubleValue());
				R0700cell17.setCellStyle(numberStyle);
			} else {
				R0700cell17.setCellValue("");
				R0700cell17.setCellStyle(textStyle);
			}
		}

		/////////// R0710 - EXCEL ROW 80 ///////////
		row = sheet.getRow(79);
		if (row == null) {
			row = sheet.createRow(79);
		}

		// Column E: overdraft
		Cell R0710cell4 = row.getCell(4, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell4.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_overdraft() != null) {
				R0710cell4.setCellValue(record1.getR0710_overdraft().doubleValue());
				R0710cell4.setCellStyle(numberStyle);
			} else {
				R0710cell4.setCellValue("");
				R0710cell4.setCellStyle(textStyle);
			}
		}

		// Column F: 0_7days
		Cell R0710cell5 = row.getCell(5, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell5.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_0_7days() != null) {
				R0710cell5.setCellValue(record1.getR0710_0_7days().doubleValue());
				R0710cell5.setCellStyle(numberStyle);
			} else {
				R0710cell5.setCellValue("");
				R0710cell5.setCellStyle(textStyle);
			}
		}

		// Column G: 8_14days
		Cell R0710cell6 = row.getCell(6, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell6.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_8_14days() != null) {
				R0710cell6.setCellValue(record1.getR0710_8_14days().doubleValue());
				R0710cell6.setCellStyle(numberStyle);
			} else {
				R0710cell6.setCellValue("");
				R0710cell6.setCellStyle(textStyle);
			}
		}

		// Column H: 15days_1months
		Cell R0710cell7 = row.getCell(7, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell7.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_15days_1months() != null) {
				R0710cell7.setCellValue(record1.getR0710_15days_1months().doubleValue());
				R0710cell7.setCellStyle(numberStyle);
			} else {
				R0710cell7.setCellValue("");
				R0710cell7.setCellStyle(textStyle);
			}
		}

		// Column I: 1_2months
		Cell R0710cell8 = row.getCell(8, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell8.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_1_2months() != null) {
				R0710cell8.setCellValue(record1.getR0710_1_2months().doubleValue());
				R0710cell8.setCellStyle(numberStyle);
			} else {
				R0710cell8.setCellValue("");
				R0710cell8.setCellStyle(textStyle);
			}
		}

		// Column J: 2_3months
		Cell R0710cell9 = row.getCell(9, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell9.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_2_3months() != null) {
				R0710cell9.setCellValue(record1.getR0710_2_3months().doubleValue());
				R0710cell9.setCellStyle(numberStyle);
			} else {
				R0710cell9.setCellValue("");
				R0710cell9.setCellStyle(textStyle);
			}
		}

		// Column K: 3_6months
		Cell R0710cell10 = row.getCell(10, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell10.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_3_6months() != null) {
				R0710cell10.setCellValue(record1.getR0710_3_6months().doubleValue());
				R0710cell10.setCellStyle(numberStyle);
			} else {
				R0710cell10.setCellValue("");
				R0710cell10.setCellStyle(textStyle);
			}
		}

		// Column L: 6_12months
		Cell R0710cell11 = row.getCell(11, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell11.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_6_12months() != null) {
				R0710cell11.setCellValue(record1.getR0710_6_12months().doubleValue());
				R0710cell11.setCellStyle(numberStyle);
			} else {
				R0710cell11.setCellValue("");
				R0710cell11.setCellStyle(textStyle);
			}
		}

		// Column M: 1_2years
		Cell R0710cell12 = row.getCell(12, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell12.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_1_2years() != null) {
				R0710cell12.setCellValue(record1.getR0710_1_2years().doubleValue());
				R0710cell12.setCellStyle(numberStyle);
			} else {
				R0710cell12.setCellValue("");
				R0710cell12.setCellStyle(textStyle);
			}
		}

		// Column N: 2_3years
		Cell R0710cell13 = row.getCell(13, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell13.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_2_3years() != null) {
				R0710cell13.setCellValue(record1.getR0710_2_3years().doubleValue());
				R0710cell13.setCellStyle(numberStyle);
			} else {
				R0710cell13.setCellValue("");
				R0710cell13.setCellStyle(textStyle);
			}
		}

		// Column O: 3_4years
		Cell R0710cell14 = row.getCell(14, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell14.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_3_4years() != null) {
				R0710cell14.setCellValue(record1.getR0710_3_4years().doubleValue());
				R0710cell14.setCellStyle(numberStyle);
			} else {
				R0710cell14.setCellValue("");
				R0710cell14.setCellStyle(textStyle);
			}
		}

		// Column P: 4_5years
		Cell R0710cell15 = row.getCell(15, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell15.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_4_5years() != null) {
				R0710cell15.setCellValue(record1.getR0710_4_5years().doubleValue());
				R0710cell15.setCellStyle(numberStyle);
			} else {
				R0710cell15.setCellValue("");
				R0710cell15.setCellStyle(textStyle);
			}
		}

		// Column Q: 5years
		Cell R0710cell16 = row.getCell(16, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell16.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_5years() != null) {
				R0710cell16.setCellValue(record1.getR0710_5years().doubleValue());
				R0710cell16.setCellStyle(numberStyle);
			} else {
				R0710cell16.setCellValue("");
				R0710cell16.setCellStyle(textStyle);
			}
		}

		// Column R: non_interest
		Cell R0710cell17 = row.getCell(17, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		if (R0710cell17.getCellType() != Cell.CELL_TYPE_FORMULA) {
			if (record1.getR0710_non_interest() != null) {
				R0710cell17.setCellValue(record1.getR0710_non_interest().doubleValue());
				R0710cell17.setCellStyle(numberStyle);
			} else {
				R0710cell17.setCellValue("");
				R0710cell17.setCellStyle(textStyle);
			}
		}
	}
	private CellStyle borderedStyle(Workbook workbook) {
		CellStyle style = workbook.createCellStyle();
		style.setBorderTop(BorderStyle.THIN);
		style.setBorderBottom(BorderStyle.THIN);
		style.setBorderLeft(BorderStyle.THIN);
		style.setBorderRight(BorderStyle.THIN);
		return style;
	}

	// ------------------------------------------------------------ detail excel

	public byte[] getBRF2_5DetailExcel(String filename, String fromdate, String todate, String currency, String dtltype,
			String type, String version) {
		try {
			java.sql.Date date = toDate(todate);
			List<?> data = isArchival(type, version) ? archivalDetailRepo.getdatabydateList(date, version)
					: detailRepo.getdatabydateList(date);
			return buildDetailExcel(data);
		} catch (Exception e) {
			logger.error("Error generating BRF2_5 detail Excel", e);
			return new byte[0];
		}
	}

	public byte[] getBRF2_5DetailExcelARCHIVAL(String filename, String fromdate, String todate, String currency,
			String dtltype, String type, String version) {
		return getBRF2_5DetailExcel(filename, fromdate, todate, currency, dtltype, "ARCHIVAL", version);
	}

	private byte[] buildDetailExcel(List<?> data) throws IOException {
		String[] headers = { "CUST ID", "ACCT NO", "ACCT NAME", "ACCT BALANCE", "ROWID", "COLUMNID", "REPORT_DATE" };
		String[] fields = { "custId", "acctNumber", "acctName", "acctBalanceInAed", "rowId", "columnId",
				"reportDate" };

		try (XSSFWorkbook workbook = new XSSFWorkbook();
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet = workbook.createSheet("BRF2_5Details");

			CellStyle headerStyle = borderedStyle(workbook);
			Font bold = workbook.createFont();
			bold.setBold(true);
			bold.setFontHeightInPoints((short) 10);
			headerStyle.setFont(bold);
			headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

			CellStyle rightHeaderStyle = workbook.createCellStyle();
			rightHeaderStyle.cloneStyleFrom(headerStyle);
			rightHeaderStyle.setAlignment(HorizontalAlignment.RIGHT);

			CellStyle dataStyle = borderedStyle(workbook);
			CellStyle balanceStyle = borderedStyle(workbook);
			balanceStyle.setAlignment(HorizontalAlignment.RIGHT);
			balanceStyle.setDataFormat(workbook.createDataFormat().getFormat("0.000"));

			Row header = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = header.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(i == 3 ? rightHeaderStyle : headerStyle);
				sheet.setColumnWidth(i, 5000);
			}

			int rowIndex = 1;
			for (Object item : data) {
				BeanWrapper bean = new BeanWrapperImpl(item);
				Row row = sheet.createRow(rowIndex++);
				for (int i = 0; i < fields.length; i++) {
					Object value = bean.getPropertyValue(fields[i]);
					Cell cell = row.createCell(i);
					if (i == 3) {
						cell.setCellValue(value != null ? ((Number) value).doubleValue() : 0.0);
						cell.setCellStyle(balanceStyle);
						continue;
					}
					if (value instanceof java.util.Date) {
						cell.setCellValue(new SimpleDateFormat("dd-MM-yyyy").format((java.util.Date) value));
					} else {
						cell.setCellValue(value != null ? value.toString() : "");
					}
					cell.setCellStyle(dataStyle);
				}
			}

			workbook.write(out);
			return out.toByteArray();
		}
	}

	// ------------------------------------------------------------ view / edit

	// Controller ippo pass panra 3 arguments
	public ModelAndView getViewOrEditPage(String acctNo, String formMode, String reportDate) {
		return getViewOrEditPage(acctNo, formMode, reportDate, null, null);
	}

	public ModelAndView getViewOrEditPage(String acctNo, String formMode, String reportDate, String rowId,
			String columnId) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_5");
		LocalDate localDate = parseReportDate(reportDate);

		StringBuilder sql = new StringBuilder(
				"SELECT * FROM " + DETAIL_TABLE + " WHERE REPORT_DATE = ? AND ACCT_NUMBER = ?");
		List<Object> args = new ArrayList<>();
		args.add(java.sql.Date.valueOf(localDate));
		args.add(acctNo);
		addKeyFilter(sql, args, rowId, columnId);

		List<CBUAE_BRF2_5_Detail_Entity> list = jdbcTemplate.query(sql.toString(),
				new BeanPropertyRowMapper<>(CBUAE_BRF2_5_Detail_Entity.class), args.toArray());

		String todate = localDate.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH));
		mv.addObject("BRF2_5", list.isEmpty() ? new CBUAE_BRF2_5_Detail_Entity() : list.get(0));
		mv.addObject("asondate", localDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
		mv.addObject("reportid", "BRF2_5");
		mv.addObject("acctNo", acctNo);
		mv.addObject("fromdate", todate);
		mv.addObject("todate", todate);
		mv.addObject("type", "BRF");
		mv.addObject("dtltype", "report");
		mv.addObject("displaymode", "edit");
		mv.addObject("formmode", formMode != null ? formMode : "edit");
		return mv;
	}

	private void addKeyFilter(StringBuilder sql, List<Object> args, String rowId, String columnId) {
		if (rowId != null && !rowId.isEmpty()) {
			sql.append(" AND ROW_ID = ?");
			args.add(rowId);
		}
		if (columnId != null && !columnId.isEmpty()) {
			sql.append(" AND COLUMN_ID = ?");
			args.add(columnId);
		}
	}

	// ------------------------------------------------------------ update

	@Transactional
	public ResponseEntity<?> updateDetailEdit(HttpServletRequest request) {
		try {
			String acctNo = request.getParameter("acctNumber");
			String balance = request.getParameter("acctBalanceInAed");
			if (balance == null || balance.trim().isEmpty()) {
				return ResponseEntity.ok("No changes were made.");
			}
			LocalDate localDate = parseReportDate(request.getParameter("reportDate"));
			java.sql.Date date = java.sql.Date.valueOf(localDate);
			BigDecimal newBalance = new BigDecimal(balance.trim());

			StringBuilder sql = new StringBuilder("UPDATE " + DETAIL_TABLE
					+ " SET ACCT_BALANCE_IN_AED = ? WHERE REPORT_DATE = ? AND ACCT_NUMBER = ?");
			List<Object> args = new ArrayList<>();
			args.add(newBalance);
			args.add(date);
			args.add(acctNo);
			addKeyFilter(sql, args, request.getParameter("rowId"), request.getParameter("columnId"));
			// Value maarinaa mattum update
			sql.append(" AND (ACCT_BALANCE_IN_AED IS NULL OR ACCT_BALANCE_IN_AED <> ?)");
			args.add(newBalance);

			if (jdbcTemplate.update(sql.toString(), args.toArray()) == 0) {
				return ResponseEntity.ok("No changes were made.");
			}

			for (String table : SUMMARY_TABLES) {
				jdbcTemplate.update("UPDATE " + table + " SET ENTITY_FLG = 'N' WHERE REPORT_DATE = ?", date);
			}

			String procedureDate = localDate.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"));
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
				@Override
				public void afterCommit() {
					try {
						jdbcTemplate.update("BEGIN " + SUMMARY_PROCEDURE + "(?); END;", procedureDate);
						logger.info("{} executed for {}", SUMMARY_PROCEDURE, procedureDate);
					} catch (Exception e) {
						logger.error("Error executing procedure after commit", e);
					}
				}
			});

			return ResponseEntity.ok("Record updated successfully!");
		} catch (Exception e) {
			logger.error("Error updating BRF2_5 record", e);
			TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body("Error updating record: " + e.getMessage());
		}
	}
}