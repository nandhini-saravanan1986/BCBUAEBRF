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

import com.bornfire.brf.entities.BRF2_6_Archival_Summary_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Archival_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Archival_Detail_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Archival_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Detail_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_6_Summary_Repo;

@Component
@Service
public class CBUAE_BRF2_6_ReportService {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF2_6_ReportService.class);

	@Autowired
	private Environment env;

	@Autowired
	SessionFactory sessionFactory;

	@Autowired
	CBUAE_BRF2_6_Detail_Repo BRF2_6_DETAIL_Repo;

	@Autowired
	CBUAE_BRF2_6_Summary_Repo BRF2_6_Summary_Repo;

	@Autowired
	BRF2_6_Archival_Summary_Repo BRF2_6_Archival_Summary_Repo;

	@Autowired
	CBUAE_BRF2_6_Archival_Detail_Repo BRF2_6_archival_detail_repo;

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

	private void writeDepositRow(Sheet sheet, int rowIdx, CellStyle numberStyle, CellStyle textStyle,
			BigDecimal... values) {
		Row row = sheet.getRow(rowIdx);
		if (row == null) {
			row = sheet.createRow(rowIdx);
		}
		// Columns E..L (4..11) for Resident; N..U (13..20) for Non-Resident (skip formula cols M=12, V=21, W=22)
		for (int i = 0; i < 8; i++) {
			writeCell(row, 4 + i, values[i], numberStyle, textStyle);
			writeCell(row, 13 + i, values[8 + i], numberStyle, textStyle);
		}
	}

	public ModelAndView getBRF2_6View(String reportId, String fromdate, String todate, String currency, String dtltype,
			Pageable pageable, String type, String version) {

		ModelAndView mv = new ModelAndView();
		sessionFactory.getCurrentSession();

		if ("ARCHIVAL".equals(type) && version != null) {
			List<CBUAE_BRF2_6_Archival_Summary_Entity> T1Master = new ArrayList<>();
			try {
				Date d1 = parseReportDate(todate);
				T1Master = BRF2_6_Archival_Summary_Repo.getdatabydateListarchival(d1, version);
			} catch (ParseException e) {
				e.printStackTrace();
			}
			mv.addObject("reportsummary", T1Master);
		} else {
			List<CBUAE_BRF2_6_Summary_Entity> T1Master = new ArrayList<>();
			try {
				Date d1 = parseReportDate(todate);
				T1Master = BRF2_6_Summary_Repo.getdatabydateList(d1);
			} catch (ParseException e) {
				e.printStackTrace();
			}
			mv.addObject("reportsummary", T1Master);
		}

		mv.setViewName("BRF/BRF2_6");
		mv.addObject("displaymode", "summary");
		return mv;
	}

	public List<Object> getBRF2_6Archival() {
		List<Object> BRF2_6Archivallist = new ArrayList<>();
		try {
			BRF2_6Archivallist = BRF2_6_Archival_Summary_Repo.getbrf2_6archival();
		} catch (Exception e) {
			logger.error("Error fetching BRF2_6 Archival data", e);
		}
		return BRF2_6Archivallist;
	}

	public ModelAndView getBRF2_6currentDtl(String reportId, String fromdate, String todate, String currency,
			String dtltype, Pageable pageable, String filter, String type, String version) {

		int pageSize = pageable.getPageSize();
		int currentPage = pageable.getPageNumber();
		int totalPages = 0;

		ModelAndView mv = new ModelAndView();
		sessionFactory.getCurrentSession();
		if ("ARCHIVAL".equals(type) && version != null) {
			List<CBUAE_BRF2_6_Archival_Detail_Entity> T1Dt1 = new ArrayList<>();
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
					T1Dt1 = BRF2_6_archival_detail_repo.GetDataByRowIdAndColumnId(rowId, columnId, d1, version);
				} else {
					T1Dt1 = BRF2_6_archival_detail_repo.getdatabydateList(d1, version, currentPage, pageSize);
					totalPages = BRF2_6_archival_detail_repo.getdatacount(d1, version);
					mv.addObject("pagination", "YES");
				}
				mv.addObject("reportdetails", T1Dt1);
				mv.addObject("reportmaster12", T1Dt1);
			} catch (ParseException e) {
				e.printStackTrace();
			}
		} else {
			List<CBUAE_BRF2_6_Detail_Entity> T1Dt1 = new ArrayList<>();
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
					T1Dt1 = BRF2_6_DETAIL_Repo.GetDataByRowIdAndColumnId(rowId, columnId, d1);
				} else {
					T1Dt1 = BRF2_6_DETAIL_Repo.getdatabydateList(d1, currentPage, pageSize);
					totalPages = BRF2_6_DETAIL_Repo.getdatacount(d1);
					mv.addObject("pagination", "YES");
				}
				mv.addObject("reportdetails", T1Dt1);
				mv.addObject("reportmaster12", T1Dt1);
			} catch (ParseException e) {
				e.printStackTrace();
			}
		}

		mv.setViewName("BRF/BRF2_6");
		mv.addObject("displaymode", "Details");
		mv.addObject("currentPage", currentPage);
		mv.addObject("totalPages", (int) Math.ceil((double) totalPages / 100));
		mv.addObject("reportsflag", "reportsflag");
		mv.addObject("menu", reportId);
		return mv;
	}

	public byte[] getBRF2_6Excel(String filename, String reportId, String fromdate, String todate, String currency,
			String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting Excel generation process in memory for BRF2_6.");
		if ("ARCHIVAL".equals(type) && version != null) {
			return getBRF2_6ExcelARCHIVAL(filename, reportId, fromdate, todate, currency, dtltype, type, version);
		}
		List<CBUAE_BRF2_6_Summary_Entity> dataList = BRF2_6_Summary_Repo.getdatabydateList(parseReportDate(todate));
		if (dataList.isEmpty()) {
			logger.warn("Service: No data found for BRF2_6 report. Returning empty result.");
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
				for (CBUAE_BRF2_6_Summary_Entity record : dataList) {
					writeDepositRow(sheet, 13, numberStyle, textStyle, record.getR0030_resi_aed_up_to_3_months(), record.getR0030_resi_aed_above_3_and_up_to_6_months(), record.getR0030_resi_aed_above_6_and_up_to_12_months(), record.getR0030_resi_aed_exceeding_12_months(), record.getR0030_resi_fcy_up_to_3_months(), record.getR0030_resi_fcy_above_3_and_up_to_6_months(), record.getR0030_resi_fcy_above_6_and_up_to_12_months(), record.getR0030_resi_fcy_exceeding_12_months(), record.getR0030_nonresi_aed_up_to_3_months(), record.getR0030_nonresi_aed_above_3_and_up_to_6_months(), record.getR0030_nonresi_aed_above_6_and_up_to_12_months(), record.getR0030_nonresi_aed_exceeding_12_months(), record.getR0030_nonresi_fcy_up_to_3_months(), record.getR0030_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0030_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0030_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 14, numberStyle, textStyle, record.getR0040_resi_aed_up_to_3_months(), record.getR0040_resi_aed_above_3_and_up_to_6_months(), record.getR0040_resi_aed_above_6_and_up_to_12_months(), record.getR0040_resi_aed_exceeding_12_months(), record.getR0040_resi_fcy_up_to_3_months(), record.getR0040_resi_fcy_above_3_and_up_to_6_months(), record.getR0040_resi_fcy_above_6_and_up_to_12_months(), record.getR0040_resi_fcy_exceeding_12_months(), record.getR0040_nonresi_aed_up_to_3_months(), record.getR0040_nonresi_aed_above_3_and_up_to_6_months(), record.getR0040_nonresi_aed_above_6_and_up_to_12_months(), record.getR0040_nonresi_aed_exceeding_12_months(), record.getR0040_nonresi_fcy_up_to_3_months(), record.getR0040_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0040_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0040_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 16, numberStyle, textStyle, record.getR0060_resi_aed_up_to_3_months(), record.getR0060_resi_aed_above_3_and_up_to_6_months(), record.getR0060_resi_aed_above_6_and_up_to_12_months(), record.getR0060_resi_aed_exceeding_12_months(), record.getR0060_resi_fcy_up_to_3_months(), record.getR0060_resi_fcy_above_3_and_up_to_6_months(), record.getR0060_resi_fcy_above_6_and_up_to_12_months(), record.getR0060_resi_fcy_exceeding_12_months(), record.getR0060_nonresi_aed_up_to_3_months(), record.getR0060_nonresi_aed_above_3_and_up_to_6_months(), record.getR0060_nonresi_aed_above_6_and_up_to_12_months(), record.getR0060_nonresi_aed_exceeding_12_months(), record.getR0060_nonresi_fcy_up_to_3_months(), record.getR0060_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0060_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0060_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 17, numberStyle, textStyle, record.getR0070_resi_aed_up_to_3_months(), record.getR0070_resi_aed_above_3_and_up_to_6_months(), record.getR0070_resi_aed_above_6_and_up_to_12_months(), record.getR0070_resi_aed_exceeding_12_months(), record.getR0070_resi_fcy_up_to_3_months(), record.getR0070_resi_fcy_above_3_and_up_to_6_months(), record.getR0070_resi_fcy_above_6_and_up_to_12_months(), record.getR0070_resi_fcy_exceeding_12_months(), record.getR0070_nonresi_aed_up_to_3_months(), record.getR0070_nonresi_aed_above_3_and_up_to_6_months(), record.getR0070_nonresi_aed_above_6_and_up_to_12_months(), record.getR0070_nonresi_aed_exceeding_12_months(), record.getR0070_nonresi_fcy_up_to_3_months(), record.getR0070_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0070_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0070_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 19, numberStyle, textStyle, record.getR0090_resi_aed_up_to_3_months(), record.getR0090_resi_aed_above_3_and_up_to_6_months(), record.getR0090_resi_aed_above_6_and_up_to_12_months(), record.getR0090_resi_aed_exceeding_12_months(), record.getR0090_resi_fcy_up_to_3_months(), record.getR0090_resi_fcy_above_3_and_up_to_6_months(), record.getR0090_resi_fcy_above_6_and_up_to_12_months(), record.getR0090_resi_fcy_exceeding_12_months(), record.getR0090_nonresi_aed_up_to_3_months(), record.getR0090_nonresi_aed_above_3_and_up_to_6_months(), record.getR0090_nonresi_aed_above_6_and_up_to_12_months(), record.getR0090_nonresi_aed_exceeding_12_months(), record.getR0090_nonresi_fcy_up_to_3_months(), record.getR0090_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0090_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0090_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 20, numberStyle, textStyle, record.getR0100_resi_aed_up_to_3_months(), record.getR0100_resi_aed_above_3_and_up_to_6_months(), record.getR0100_resi_aed_above_6_and_up_to_12_months(), record.getR0100_resi_aed_exceeding_12_months(), record.getR0100_resi_fcy_up_to_3_months(), record.getR0100_resi_fcy_above_3_and_up_to_6_months(), record.getR0100_resi_fcy_above_6_and_up_to_12_months(), record.getR0100_resi_fcy_exceeding_12_months(), record.getR0100_nonresi_aed_up_to_3_months(), record.getR0100_nonresi_aed_above_3_and_up_to_6_months(), record.getR0100_nonresi_aed_above_6_and_up_to_12_months(), record.getR0100_nonresi_aed_exceeding_12_months(), record.getR0100_nonresi_fcy_up_to_3_months(), record.getR0100_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0100_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0100_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 22, numberStyle, textStyle, record.getR0120_resi_aed_up_to_3_months(), record.getR0120_resi_aed_above_3_and_up_to_6_months(), record.getR0120_resi_aed_above_6_and_up_to_12_months(), record.getR0120_resi_aed_exceeding_12_months(), record.getR0120_resi_fcy_up_to_3_months(), record.getR0120_resi_fcy_above_3_and_up_to_6_months(), record.getR0120_resi_fcy_above_6_and_up_to_12_months(), record.getR0120_resi_fcy_exceeding_12_months(), record.getR0120_nonresi_aed_up_to_3_months(), record.getR0120_nonresi_aed_above_3_and_up_to_6_months(), record.getR0120_nonresi_aed_above_6_and_up_to_12_months(), record.getR0120_nonresi_aed_exceeding_12_months(), record.getR0120_nonresi_fcy_up_to_3_months(), record.getR0120_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0120_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0120_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 23, numberStyle, textStyle, record.getR0130_resi_aed_up_to_3_months(), record.getR0130_resi_aed_above_3_and_up_to_6_months(), record.getR0130_resi_aed_above_6_and_up_to_12_months(), record.getR0130_resi_aed_exceeding_12_months(), record.getR0130_resi_fcy_up_to_3_months(), record.getR0130_resi_fcy_above_3_and_up_to_6_months(), record.getR0130_resi_fcy_above_6_and_up_to_12_months(), record.getR0130_resi_fcy_exceeding_12_months(), record.getR0130_nonresi_aed_up_to_3_months(), record.getR0130_nonresi_aed_above_3_and_up_to_6_months(), record.getR0130_nonresi_aed_above_6_and_up_to_12_months(), record.getR0130_nonresi_aed_exceeding_12_months(), record.getR0130_nonresi_fcy_up_to_3_months(), record.getR0130_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0130_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0130_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 25, numberStyle, textStyle, record.getR0150_resi_aed_up_to_3_months(), record.getR0150_resi_aed_above_3_and_up_to_6_months(), record.getR0150_resi_aed_above_6_and_up_to_12_months(), record.getR0150_resi_aed_exceeding_12_months(), record.getR0150_resi_fcy_up_to_3_months(), record.getR0150_resi_fcy_above_3_and_up_to_6_months(), record.getR0150_resi_fcy_above_6_and_up_to_12_months(), record.getR0150_resi_fcy_exceeding_12_months(), record.getR0150_nonresi_aed_up_to_3_months(), record.getR0150_nonresi_aed_above_3_and_up_to_6_months(), record.getR0150_nonresi_aed_above_6_and_up_to_12_months(), record.getR0150_nonresi_aed_exceeding_12_months(), record.getR0150_nonresi_fcy_up_to_3_months(), record.getR0150_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0150_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0150_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 26, numberStyle, textStyle, record.getR0160_resi_aed_up_to_3_months(), record.getR0160_resi_aed_above_3_and_up_to_6_months(), record.getR0160_resi_aed_above_6_and_up_to_12_months(), record.getR0160_resi_aed_exceeding_12_months(), record.getR0160_resi_fcy_up_to_3_months(), record.getR0160_resi_fcy_above_3_and_up_to_6_months(), record.getR0160_resi_fcy_above_6_and_up_to_12_months(), record.getR0160_resi_fcy_exceeding_12_months(), record.getR0160_nonresi_aed_up_to_3_months(), record.getR0160_nonresi_aed_above_3_and_up_to_6_months(), record.getR0160_nonresi_aed_above_6_and_up_to_12_months(), record.getR0160_nonresi_aed_exceeding_12_months(), record.getR0160_nonresi_fcy_up_to_3_months(), record.getR0160_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0160_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0160_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 28, numberStyle, textStyle, record.getR0180_resi_aed_up_to_3_months(), record.getR0180_resi_aed_above_3_and_up_to_6_months(), record.getR0180_resi_aed_above_6_and_up_to_12_months(), record.getR0180_resi_aed_exceeding_12_months(), record.getR0180_resi_fcy_up_to_3_months(), record.getR0180_resi_fcy_above_3_and_up_to_6_months(), record.getR0180_resi_fcy_above_6_and_up_to_12_months(), record.getR0180_resi_fcy_exceeding_12_months(), record.getR0180_nonresi_aed_up_to_3_months(), record.getR0180_nonresi_aed_above_3_and_up_to_6_months(), record.getR0180_nonresi_aed_above_6_and_up_to_12_months(), record.getR0180_nonresi_aed_exceeding_12_months(), record.getR0180_nonresi_fcy_up_to_3_months(), record.getR0180_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0180_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0180_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 29, numberStyle, textStyle, record.getR0190_resi_aed_up_to_3_months(), record.getR0190_resi_aed_above_3_and_up_to_6_months(), record.getR0190_resi_aed_above_6_and_up_to_12_months(), record.getR0190_resi_aed_exceeding_12_months(), record.getR0190_resi_fcy_up_to_3_months(), record.getR0190_resi_fcy_above_3_and_up_to_6_months(), record.getR0190_resi_fcy_above_6_and_up_to_12_months(), record.getR0190_resi_fcy_exceeding_12_months(), record.getR0190_nonresi_aed_up_to_3_months(), record.getR0190_nonresi_aed_above_3_and_up_to_6_months(), record.getR0190_nonresi_aed_above_6_and_up_to_12_months(), record.getR0190_nonresi_aed_exceeding_12_months(), record.getR0190_nonresi_fcy_up_to_3_months(), record.getR0190_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0190_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0190_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 31, numberStyle, textStyle, record.getR0210_resi_aed_up_to_3_months(), record.getR0210_resi_aed_above_3_and_up_to_6_months(), record.getR0210_resi_aed_above_6_and_up_to_12_months(), record.getR0210_resi_aed_exceeding_12_months(), record.getR0210_resi_fcy_up_to_3_months(), record.getR0210_resi_fcy_above_3_and_up_to_6_months(), record.getR0210_resi_fcy_above_6_and_up_to_12_months(), record.getR0210_resi_fcy_exceeding_12_months(), record.getR0210_nonresi_aed_up_to_3_months(), record.getR0210_nonresi_aed_above_3_and_up_to_6_months(), record.getR0210_nonresi_aed_above_6_and_up_to_12_months(), record.getR0210_nonresi_aed_exceeding_12_months(), record.getR0210_nonresi_fcy_up_to_3_months(), record.getR0210_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0210_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0210_nonresi_fcy_exceeding_12_months());
				}
				workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			}

			workbook.write(out);
			return out.toByteArray();
		}
	}

	public byte[] getBRF2_6ExcelARCHIVAL(String filename, String reportId, String fromdate, String todate,
			String currency, String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting Archival Excel generation process in memory for BRF2_6.");
		List<CBUAE_BRF2_6_Archival_Summary_Entity> dataList = BRF2_6_Archival_Summary_Repo
				.getdatabydateListarchival(parseReportDate(todate), version);
		if (dataList.isEmpty()) {
			logger.warn("Service: No data found for BRF2_6 archival report. Returning empty result.");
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
				for (CBUAE_BRF2_6_Archival_Summary_Entity record : dataList) {
					writeDepositRow(sheet, 13, numberStyle, textStyle, record.getR0030_resi_aed_up_to_3_months(), record.getR0030_resi_aed_above_3_and_up_to_6_months(), record.getR0030_resi_aed_above_6_and_up_to_12_months(), record.getR0030_resi_aed_exceeding_12_months(), record.getR0030_resi_fcy_up_to_3_months(), record.getR0030_resi_fcy_above_3_and_up_to_6_months(), record.getR0030_resi_fcy_above_6_and_up_to_12_months(), record.getR0030_resi_fcy_exceeding_12_months(), record.getR0030_nonresi_aed_up_to_3_months(), record.getR0030_nonresi_aed_above_3_and_up_to_6_months(), record.getR0030_nonresi_aed_above_6_and_up_to_12_months(), record.getR0030_nonresi_aed_exceeding_12_months(), record.getR0030_nonresi_fcy_up_to_3_months(), record.getR0030_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0030_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0030_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 14, numberStyle, textStyle, record.getR0040_resi_aed_up_to_3_months(), record.getR0040_resi_aed_above_3_and_up_to_6_months(), record.getR0040_resi_aed_above_6_and_up_to_12_months(), record.getR0040_resi_aed_exceeding_12_months(), record.getR0040_resi_fcy_up_to_3_months(), record.getR0040_resi_fcy_above_3_and_up_to_6_months(), record.getR0040_resi_fcy_above_6_and_up_to_12_months(), record.getR0040_resi_fcy_exceeding_12_months(), record.getR0040_nonresi_aed_up_to_3_months(), record.getR0040_nonresi_aed_above_3_and_up_to_6_months(), record.getR0040_nonresi_aed_above_6_and_up_to_12_months(), record.getR0040_nonresi_aed_exceeding_12_months(), record.getR0040_nonresi_fcy_up_to_3_months(), record.getR0040_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0040_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0040_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 16, numberStyle, textStyle, record.getR0060_resi_aed_up_to_3_months(), record.getR0060_resi_aed_above_3_and_up_to_6_months(), record.getR0060_resi_aed_above_6_and_up_to_12_months(), record.getR0060_resi_aed_exceeding_12_months(), record.getR0060_resi_fcy_up_to_3_months(), record.getR0060_resi_fcy_above_3_and_up_to_6_months(), record.getR0060_resi_fcy_above_6_and_up_to_12_months(), record.getR0060_resi_fcy_exceeding_12_months(), record.getR0060_nonresi_aed_up_to_3_months(), record.getR0060_nonresi_aed_above_3_and_up_to_6_months(), record.getR0060_nonresi_aed_above_6_and_up_to_12_months(), record.getR0060_nonresi_aed_exceeding_12_months(), record.getR0060_nonresi_fcy_up_to_3_months(), record.getR0060_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0060_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0060_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 17, numberStyle, textStyle, record.getR0070_resi_aed_up_to_3_months(), record.getR0070_resi_aed_above_3_and_up_to_6_months(), record.getR0070_resi_aed_above_6_and_up_to_12_months(), record.getR0070_resi_aed_exceeding_12_months(), record.getR0070_resi_fcy_up_to_3_months(), record.getR0070_resi_fcy_above_3_and_up_to_6_months(), record.getR0070_resi_fcy_above_6_and_up_to_12_months(), record.getR0070_resi_fcy_exceeding_12_months(), record.getR0070_nonresi_aed_up_to_3_months(), record.getR0070_nonresi_aed_above_3_and_up_to_6_months(), record.getR0070_nonresi_aed_above_6_and_up_to_12_months(), record.getR0070_nonresi_aed_exceeding_12_months(), record.getR0070_nonresi_fcy_up_to_3_months(), record.getR0070_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0070_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0070_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 19, numberStyle, textStyle, record.getR0090_resi_aed_up_to_3_months(), record.getR0090_resi_aed_above_3_and_up_to_6_months(), record.getR0090_resi_aed_above_6_and_up_to_12_months(), record.getR0090_resi_aed_exceeding_12_months(), record.getR0090_resi_fcy_up_to_3_months(), record.getR0090_resi_fcy_above_3_and_up_to_6_months(), record.getR0090_resi_fcy_above_6_and_up_to_12_months(), record.getR0090_resi_fcy_exceeding_12_months(), record.getR0090_nonresi_aed_up_to_3_months(), record.getR0090_nonresi_aed_above_3_and_up_to_6_months(), record.getR0090_nonresi_aed_above_6_and_up_to_12_months(), record.getR0090_nonresi_aed_exceeding_12_months(), record.getR0090_nonresi_fcy_up_to_3_months(), record.getR0090_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0090_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0090_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 20, numberStyle, textStyle, record.getR0100_resi_aed_up_to_3_months(), record.getR0100_resi_aed_above_3_and_up_to_6_months(), record.getR0100_resi_aed_above_6_and_up_to_12_months(), record.getR0100_resi_aed_exceeding_12_months(), record.getR0100_resi_fcy_up_to_3_months(), record.getR0100_resi_fcy_above_3_and_up_to_6_months(), record.getR0100_resi_fcy_above_6_and_up_to_12_months(), record.getR0100_resi_fcy_exceeding_12_months(), record.getR0100_nonresi_aed_up_to_3_months(), record.getR0100_nonresi_aed_above_3_and_up_to_6_months(), record.getR0100_nonresi_aed_above_6_and_up_to_12_months(), record.getR0100_nonresi_aed_exceeding_12_months(), record.getR0100_nonresi_fcy_up_to_3_months(), record.getR0100_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0100_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0100_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 22, numberStyle, textStyle, record.getR0120_resi_aed_up_to_3_months(), record.getR0120_resi_aed_above_3_and_up_to_6_months(), record.getR0120_resi_aed_above_6_and_up_to_12_months(), record.getR0120_resi_aed_exceeding_12_months(), record.getR0120_resi_fcy_up_to_3_months(), record.getR0120_resi_fcy_above_3_and_up_to_6_months(), record.getR0120_resi_fcy_above_6_and_up_to_12_months(), record.getR0120_resi_fcy_exceeding_12_months(), record.getR0120_nonresi_aed_up_to_3_months(), record.getR0120_nonresi_aed_above_3_and_up_to_6_months(), record.getR0120_nonresi_aed_above_6_and_up_to_12_months(), record.getR0120_nonresi_aed_exceeding_12_months(), record.getR0120_nonresi_fcy_up_to_3_months(), record.getR0120_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0120_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0120_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 23, numberStyle, textStyle, record.getR0130_resi_aed_up_to_3_months(), record.getR0130_resi_aed_above_3_and_up_to_6_months(), record.getR0130_resi_aed_above_6_and_up_to_12_months(), record.getR0130_resi_aed_exceeding_12_months(), record.getR0130_resi_fcy_up_to_3_months(), record.getR0130_resi_fcy_above_3_and_up_to_6_months(), record.getR0130_resi_fcy_above_6_and_up_to_12_months(), record.getR0130_resi_fcy_exceeding_12_months(), record.getR0130_nonresi_aed_up_to_3_months(), record.getR0130_nonresi_aed_above_3_and_up_to_6_months(), record.getR0130_nonresi_aed_above_6_and_up_to_12_months(), record.getR0130_nonresi_aed_exceeding_12_months(), record.getR0130_nonresi_fcy_up_to_3_months(), record.getR0130_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0130_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0130_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 25, numberStyle, textStyle, record.getR0150_resi_aed_up_to_3_months(), record.getR0150_resi_aed_above_3_and_up_to_6_months(), record.getR0150_resi_aed_above_6_and_up_to_12_months(), record.getR0150_resi_aed_exceeding_12_months(), record.getR0150_resi_fcy_up_to_3_months(), record.getR0150_resi_fcy_above_3_and_up_to_6_months(), record.getR0150_resi_fcy_above_6_and_up_to_12_months(), record.getR0150_resi_fcy_exceeding_12_months(), record.getR0150_nonresi_aed_up_to_3_months(), record.getR0150_nonresi_aed_above_3_and_up_to_6_months(), record.getR0150_nonresi_aed_above_6_and_up_to_12_months(), record.getR0150_nonresi_aed_exceeding_12_months(), record.getR0150_nonresi_fcy_up_to_3_months(), record.getR0150_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0150_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0150_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 26, numberStyle, textStyle, record.getR0160_resi_aed_up_to_3_months(), record.getR0160_resi_aed_above_3_and_up_to_6_months(), record.getR0160_resi_aed_above_6_and_up_to_12_months(), record.getR0160_resi_aed_exceeding_12_months(), record.getR0160_resi_fcy_up_to_3_months(), record.getR0160_resi_fcy_above_3_and_up_to_6_months(), record.getR0160_resi_fcy_above_6_and_up_to_12_months(), record.getR0160_resi_fcy_exceeding_12_months(), record.getR0160_nonresi_aed_up_to_3_months(), record.getR0160_nonresi_aed_above_3_and_up_to_6_months(), record.getR0160_nonresi_aed_above_6_and_up_to_12_months(), record.getR0160_nonresi_aed_exceeding_12_months(), record.getR0160_nonresi_fcy_up_to_3_months(), record.getR0160_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0160_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0160_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 28, numberStyle, textStyle, record.getR0180_resi_aed_up_to_3_months(), record.getR0180_resi_aed_above_3_and_up_to_6_months(), record.getR0180_resi_aed_above_6_and_up_to_12_months(), record.getR0180_resi_aed_exceeding_12_months(), record.getR0180_resi_fcy_up_to_3_months(), record.getR0180_resi_fcy_above_3_and_up_to_6_months(), record.getR0180_resi_fcy_above_6_and_up_to_12_months(), record.getR0180_resi_fcy_exceeding_12_months(), record.getR0180_nonresi_aed_up_to_3_months(), record.getR0180_nonresi_aed_above_3_and_up_to_6_months(), record.getR0180_nonresi_aed_above_6_and_up_to_12_months(), record.getR0180_nonresi_aed_exceeding_12_months(), record.getR0180_nonresi_fcy_up_to_3_months(), record.getR0180_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0180_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0180_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 29, numberStyle, textStyle, record.getR0190_resi_aed_up_to_3_months(), record.getR0190_resi_aed_above_3_and_up_to_6_months(), record.getR0190_resi_aed_above_6_and_up_to_12_months(), record.getR0190_resi_aed_exceeding_12_months(), record.getR0190_resi_fcy_up_to_3_months(), record.getR0190_resi_fcy_above_3_and_up_to_6_months(), record.getR0190_resi_fcy_above_6_and_up_to_12_months(), record.getR0190_resi_fcy_exceeding_12_months(), record.getR0190_nonresi_aed_up_to_3_months(), record.getR0190_nonresi_aed_above_3_and_up_to_6_months(), record.getR0190_nonresi_aed_above_6_and_up_to_12_months(), record.getR0190_nonresi_aed_exceeding_12_months(), record.getR0190_nonresi_fcy_up_to_3_months(), record.getR0190_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0190_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0190_nonresi_fcy_exceeding_12_months());
					writeDepositRow(sheet, 31, numberStyle, textStyle, record.getR0210_resi_aed_up_to_3_months(), record.getR0210_resi_aed_above_3_and_up_to_6_months(), record.getR0210_resi_aed_above_6_and_up_to_12_months(), record.getR0210_resi_aed_exceeding_12_months(), record.getR0210_resi_fcy_up_to_3_months(), record.getR0210_resi_fcy_above_3_and_up_to_6_months(), record.getR0210_resi_fcy_above_6_and_up_to_12_months(), record.getR0210_resi_fcy_exceeding_12_months(), record.getR0210_nonresi_aed_up_to_3_months(), record.getR0210_nonresi_aed_above_3_and_up_to_6_months(), record.getR0210_nonresi_aed_above_6_and_up_to_12_months(), record.getR0210_nonresi_aed_exceeding_12_months(), record.getR0210_nonresi_fcy_up_to_3_months(), record.getR0210_nonresi_fcy_above_3_and_up_to_6_months(), record.getR0210_nonresi_fcy_above_6_and_up_to_12_months(), record.getR0210_nonresi_fcy_exceeding_12_months());
				}
				workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			}

			workbook.write(out);
			return out.toByteArray();
		}
	}

	public byte[] getBRF2_6DetailExcel(String filename, String fromdate, String todate, String currency, String dtltype,
			String type, String version) {
		try {
			logger.info("Generating Excel for BRF2_6 Details...");
			if ("ARCHIVAL".equals(type) && version != null) {
				return getBRF2_6DetailExcelARCHIVAL(filename, fromdate, todate, currency, dtltype, type, version);
			}
			XSSFWorkbook workbook = new XSSFWorkbook();
			XSSFSheet sheet = workbook.createSheet("BRF2_6Details");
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
			List<CBUAE_BRF2_6_Detail_Entity> reportData = BRF2_6_DETAIL_Repo.getdatabydateList(parsedToDate);
			if (reportData != null && !reportData.isEmpty()) {
				int rowIndex = 1;
				for (CBUAE_BRF2_6_Detail_Entity item : reportData) {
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
			logger.error("Error generating BRF2_6 Detail Excel", e);
			return new byte[0];
		}
	}

	public byte[] getBRF2_6DetailExcelARCHIVAL(String filename, String fromdate, String todate, String currency,
			String dtltype, String type, String version) {
		try {
			logger.info("Generating Excel for BRF2_6 ARCHIVAL Details...");
			XSSFWorkbook workbook = new XSSFWorkbook();
			XSSFSheet sheet = workbook.createSheet("BRF2_6Details");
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
			List<CBUAE_BRF2_6_Archival_Detail_Entity> reportData = BRF2_6_archival_detail_repo
					.getdatabydateList(parsedToDate, version);
			if (reportData != null && !reportData.isEmpty()) {
				int rowIndex = 1;
				for (CBUAE_BRF2_6_Archival_Detail_Entity item : reportData) {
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
			logger.error("Error generating BRF2_6 Archival Detail Excel", e);
			return new byte[0];
		}
	}

	public ModelAndView getViewOrEditPage(String custId, String acctNo, String formMode, String reportDate) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_6");
		if (acctNo != null && !acctNo.isEmpty()) {
			try {
				List<Map<String, Object>> rows;
				if (reportDate != null && !reportDate.trim().isEmpty()) {
					Date parsedDate = parseReportDate(reportDate.trim());
					java.sql.Date sqlDate = new java.sql.Date(parsedDate.getTime());
					if (custId != null && !custId.trim().isEmpty()) {
						rows = jdbcTemplate.queryForList(
								"SELECT * FROM CBUAE_BRF2_6_DETAILTABLE WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ? AND CUST_ID = ?",
								sqlDate, acctNo, custId.trim());
					} else {
						rows = jdbcTemplate.queryForList(
								"SELECT * FROM CBUAE_BRF2_6_DETAILTABLE WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ?",
								sqlDate, acctNo);
					}
				} else {
					rows = jdbcTemplate.queryForList(
							"SELECT * FROM CBUAE_BRF2_6_DETAILTABLE WHERE ACCT_NUMBER = ?", acctNo);
				}
				if (!rows.isEmpty()) {
					Map<String, Object> r = rows.get(0);
					CBUAE_BRF2_6_Detail_Entity entity = new CBUAE_BRF2_6_Detail_Entity();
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
					mv.addObject("BRF2_6", entity);
				}
			} catch (Exception e) {
				logger.error("Error fetching BRF2_6 detail record for ACCT_NO: {}", acctNo, e);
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
			String custId = request.getParameter("custId");
			String acctNo = request.getParameter("acctNumber");
			String rowId = request.getParameter("rowId");
			String columnId = request.getParameter("columnId");
			String balanceStr = request.getParameter("acctBalanceInAed");
			String acctName = request.getParameter("acctName");
			String reportDateStr = request.getParameter("reportDate");

			logger.info("Received update for BRF2_6 ACCT_NO: {}, CUST_ID: {}, ROW_ID: {}, COLUMN_ID: {}", acctNo, custId, rowId, columnId);
			if (acctNo == null || acctNo.isEmpty() || reportDateStr == null || reportDateStr.isEmpty()
					|| custId == null || custId.isEmpty() || rowId == null || rowId.isEmpty()
					|| columnId == null || columnId.isEmpty()) {
				return ResponseEntity.badRequest().body("Account key fields missing!");
			}

			Date reportDate = new SimpleDateFormat("yyyy-MM-dd").parse(reportDateStr);
			java.sql.Date sqlDate = new java.sql.Date(reportDate.getTime());

			List<Map<String, Object>> rows = jdbcTemplate.queryForList(
					"SELECT ACCT_NAME, ACCT_BALANCE_IN_AED FROM CBUAE_BRF2_6_DETAILTABLE WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ? AND CUST_ID = ? AND ROW_ID = ? AND COLUMN_ID = ?",
					sqlDate, acctNo, custId, rowId, columnId);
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
						"UPDATE CBUAE_BRF2_6_DETAILTABLE SET ACCT_NAME = ?, ACCT_BALANCE_IN_AED = ? WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ? AND CUST_ID = ? AND ROW_ID = ? AND COLUMN_ID = ?",
						updateAcctName, updateBalance, sqlDate, acctNo, custId, rowId, columnId);
				jdbcTemplate.update(
						"UPDATE CBUAE_BRF2_6_SUMMARYTABLE SET ENTITY_FLG = 'N' WHERE TRUNC(REPORT_DATE) = ?",
						sqlDate);
				String formattedDate = new SimpleDateFormat("dd-MM-yyyy").format(reportDate);
				TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
					@Override
					public void afterCommit() {
						try {
							jdbcTemplate.update("BEGIN CBUAE_BRF2_6_SUMMARY_PROCEDURE(?); END;", formattedDate);
						} catch (Exception e) {
							logger.error("Error executing CBUAE_BRF2_6_SUMMARY_PROCEDURE after commit", e);
						}
					}
				});
				return ResponseEntity.ok("Record updated successfully!");
			}
			return ResponseEntity.ok("No changes were made.");
		} catch (Exception e) {
			logger.error("Error updating BRF2_6 record", e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body("Error updating record: " + e.getMessage());
		}
	}
}
