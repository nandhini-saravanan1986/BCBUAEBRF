package com.bornfire.brf.services;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
import org.hibernate.Session;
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
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.ModelAndView;

import com.bornfire.brf.entities.CBUAE_BRF1_12_Archival_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF1_12_Archival_Detail_Repo;
import com.bornfire.brf.entities.CBUAE_BRF1_12_Archival_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF1_12_Archival_Summary_Repo;


@Component
@Service
public class CBUAE_BRF1_12_ReportService {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF1_1_ReportService.class);

	@Autowired
	AuditService auditService;

	@Autowired
	private Environment env;

	@Autowired
	SessionFactory sessionFactory;

	@Autowired
	CBUAE_BRF1_12_Archival_Detail_Repo BRF1_12_archival_detail_repo;

	@Autowired
	CBUAE_BRF1_12_Archival_Summary_Repo BRF1_12_Archival_Summary_Repo;

	SimpleDateFormat dateformat = new SimpleDateFormat("dd-MMM-yyyy");

	public ModelAndView getBRF1_12View(String reportId, String fromdate, String todate, String currency, String dtltype,
			Pageable pageable, String type, String version) {
		System.out.println("brf1_12");
		ModelAndView mv = new ModelAndView();
		Session hs = sessionFactory.getCurrentSession();
		int pageSize = pageable.getPageSize();
		int currentPage = pageable.getPageNumber();
		int startItem = currentPage * pageSize;
		if (type.equals("ARCHIVAL") & version != null) {
			 List<Map<String, Object>> reportList = new ArrayList<Map<String, Object>>();
			try {
				Date d1 = dateformat.parse(todate);

				//T1Master = BRF1_12_Archival_Summary_Repo.getdatabydateListarchival(dateformat.parse(todate), version);
				String sql = "SELECT *  FROM CBUAE_BRF1_12_SUMMARYTABLE WHERE report_date = ? AND REPORT_VERSION = ? ";
		        reportList = jdbcTemplate.queryForList(sql, todate,version);
			} catch (ParseException e) {
				e.printStackTrace();
			}
			mv.addObject("reportsummary", reportList);
		}

		else {

			 List<Map<String, Object>> reportList = new ArrayList<Map<String, Object>>();
			try {
				Date d1 = dateformat.parse(todate);
				// T1rep = t1CurProdServiceRepo.getT1CurProdServices(d1);

				// T1Master = hs.createQuery("from BRF1_REPORT_ENTITY a where a.report_date = ?1
				// ", BRF1_REPORT_ENTITY.class)
				// .setParameter(1, df.parse(todate)).getResultList();
				//T1Master = BRF1_12Summary_Repo.getdatabydateList(dateformat.parse(todate));
				String sql = "SELECT *  FROM CBUAE_BRF1_12_SUMMARYTABLE WHERE report_date = ?";
		        reportList = jdbcTemplate.queryForList(sql, todate);
			} catch (ParseException e) {
				e.printStackTrace();
			}
			mv.addObject("reportsummary", reportList);
		}

		// T1rep = t1CurProdServiceRepo.getT1CurProdServices(d1);

		mv.setViewName("BRF/BRF1_12");

		// mv.addObject("reportmaster", T1Master);
		mv.addObject("displaymode", "summary");
		// mv.addObject("reportsflag", "reportsflag");
		// mv.addObject("menu", reportId);
		System.out.println("scv" + mv.getViewName());

		return mv;

	}

	public ModelAndView getBRF1_12currentDtl(String reportId, String fromdate, String todate, String currency,
			String dtltype, Pageable pageable, String filter, String type, String version) {

		int pageSize = pageable.getPageSize();
		int currentPage = pageable.getPageNumber();
		int totalPages = 0;

		ModelAndView mv = new ModelAndView();
		/*
		 * if (type.equals("ARCHIVAL") & version != null) { System.out.println(version);
		 * List<CBUAE_BRF1_12_Archival_Detail_Entity> T1Dt1 = new
		 * ArrayList<CBUAE_BRF1_12_Archival_Detail_Entity>(); try { Date d1 =
		 * dateformat.parse(todate); String rowId = null; String columnId = null;
		 * 
		 * // ✅ Split the filter string here if (filter != null && filter.contains(","))
		 * { String[] parts = filter.split(","); if (parts.length >= 2) { rowId =
		 * parts[0]; columnId = parts[1]; } }
		 * 
		 * if (rowId != null && columnId != null) { T1Dt1 =
		 * BRF1_12_archival_detail_repo.GetDataByRowIdAndColumnId(rowId, columnId,
		 * dateformat.parse(todate), version);
		 * 
		 * System.out.println("countavd" + T1Dt1.size()); } else { T1Dt1 =
		 * BRF1_12_archival_detail_repo.getdatabydateList(d1, version, currentPage,
		 * pageSize); totalPages =
		 * BRF1_12_archival_detail_repo.getdatacount(dateformat.parse(todate), version);
		 * mv.addObject("pagination", "YES"); System.out.println("countavd" +
		 * T1Dt1.size()); }
		 * 
		 * mv.addObject("reportdetails", T1Dt1); mv.addObject("reportmaster12", T1Dt1);
		 * 
		 * } catch (ParseException e) { e.printStackTrace(); }
		 * 
		 * } else {
		 */
			System.out.println(type);
			List<Map<String, Object>> T1Dt1 = new ArrayList<Map<String, Object>>();

			try {
				Date d1 = dateformat.parse(todate);

				String rowId = null;
				String columnId = null;

				// ✅ Split the filter string here
				if (filter != null && filter.contains(",")) {
					String[] parts = filter.split(",");
					if (parts.length >= 2) {
						rowId = parts[0];
						columnId = parts[1];
					}
				}

				if (rowId != null && columnId != null) {
					//T1Dt1 = BRF1_1_DETAIL_Repo.GetDataByRowIdAndColumnId(rowId, columnId, dateformat.parse(todate));
					String sql = "SELECT * FROM CBUAE_BRF1_12_DETAILTABLE WHERE report_date =  ? AND ROW_ID = ? AND COLUMN_ID= ? ";
					T1Dt1 = jdbcTemplate.queryForList(sql, todate,rowId, columnId,version);
				} else {
					//T1Dt1 = BRF1_1_DETAIL_Repo.getdatabydateList(dateformat.parse(todate),currentPage,pageSize);
					//totalPages = BRF1_1_DETAIL_Repo.getdatacount(dateformat.parse(todate));
					String sql = "SELECT * FROM CBUAE_BRF1_12_DETAILTABLE " + "WHERE REPORT_DATE = ? "
							+ "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
					T1Dt1 = jdbcTemplate.queryForList(sql, dateformat.parse(todate), currentPage, pageSize);
					String sql2 = "select count(*) from CBUAE_BRF1_12_DETAILTABLE where REPORT_DATE= ? ";
					totalPages=jdbcTemplate.queryForObject(sql2,Integer.class, dateformat.parse(todate));
					mv.addObject("pagination","YES");
				}

				mv.addObject("reportdetails", T1Dt1);
				mv.addObject("reportmaster12", T1Dt1);
				System.out.println("LISTCOUNT" + T1Dt1.size());

			} catch (ParseException e) {
				e.printStackTrace();
			}
		

		mv.setViewName("BRF/BRF1_12");
		mv.addObject("displaymode", "Details");
		mv.addObject("currentPage", currentPage);
		System.out.println("totalPages" + (int) Math.ceil((double) totalPages / 100));
		mv.addObject("totalPages", (int) Math.ceil((double) totalPages / 100));
		mv.addObject("reportsflag", "reportsflag");
		mv.addObject("menu", reportId);
		return mv;
	}
	private <T> T getVal(Map<String, Object> record, String columnName, Class<T> type) {
	    Object value = record.get(columnName);
	    return value == null ? null : type.cast(value);
	}

	public List<Object> getBRF1_12Archival() {
		List<Object> BRF1_12Archivallist = new ArrayList<>();
		try {
			// BRF1_1Archivallist = BRF1_1_Summary_Archival_Repo.getbrf1_1archival();

			String sql = "SELECT REPORT_DATE, REPORT_VERSION  FROM CBUAE_BRF1_12_SUMMARYTABLE "
					+ "WHERE REPORT_DATE < (SELECT MAX(REPORT_DATE) FROM CBUAE_BRF1_12_SUMMARYTABLE) "
					+ "ORDER BY REPORT_DATE DESC";
			BRF1_12Archivallist = jdbcTemplate.query(sql, (rs, rowNum) -> {
				return new Object[] { rs.getObject("REPORT_DATE"), rs.getObject("REPORT_VERSION") };
			});
			System.out.println("countser" + BRF1_12Archivallist.size());
		} catch (Exception e) {
			// Log the exception
			System.err.println("Error fetching BRF1_12 Archival data: " + e.getMessage());
			e.printStackTrace();

			// Optionally, you can rethrow it or return empty list
			// throw new RuntimeException("Failed to fetch data", e);
		}
		return BRF1_12Archivallist;
	}
	public byte[] getBRF1_12Excel(String filename, String reportId, String fromdate, String todate, String currency,
			String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting Excel generation process in memory.");
		List<Map<String, Object>> reportList = new ArrayList<Map<String, Object>>();
		if (type.equals("ARCHIVAL") & version != null) {
			//byte[] ARCHIVALreport = getBRF1_12ExcelARCHIVAL(filename, reportId, fromdate, todate, currency, dtltype,type, version);
			//return ARCHIVALreport;
					String sql = "SELECT *  FROM CBUAE_BRF1_12_SUMMARYTABLE  WHERE report_date = ? AND REPORT_VERSION = ?";
					reportList = jdbcTemplate.queryForList(sql, todate,version);
		}
		else {
			//List<CBUAE_BRF1_1_Summary_Entity> dataList = BRF1_1REPORT_Repo.getdatabydateList(dateformat.parse(todate));
				String sql = "SELECT *  FROM CBUAE_BRF1_12_SUMMARYTABLE  WHERE report_date = ?";
				reportList = jdbcTemplate.queryForList(sql, todate);
			}
		if (reportList.isEmpty()) {
			logger.warn("Service: No data found for BRF1.12 report. Returning empty result.");
			return new byte[0];
		}

		String templateDir = env.getProperty("output.exportpathtemp");
		String templateFileName = filename;
		System.out.println(filename);
		Path templatePath = Paths.get(templateDir, templateFileName);
		System.out.println(templatePath);

		logger.info("Service: Attempting to load template from path: {}", templatePath.toAbsolutePath());

		if (!Files.exists(templatePath)) {
			// This specific exception will be caught by the controller.
			throw new FileNotFoundException("Template file not found at: " + templatePath.toAbsolutePath());
		}
		if (!Files.isReadable(templatePath)) {
			// A specific exception for permission errors.
			throw new SecurityException(
					"Template file exists but is not readable (check permissions): " + templatePath.toAbsolutePath());
		}

		// This try-with-resources block is perfect. It guarantees all resources are
		// closed automatically.
		try (InputStream templateInputStream = Files.newInputStream(templatePath);
				Workbook workbook = WorkbookFactory.create(templateInputStream);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {

			Sheet sheet = workbook.getSheetAt(0);

			// --- Style Definitions ---
			CreationHelper createHelper = workbook.getCreationHelper();

			CellStyle dateStyle = workbook.createCellStyle();
			dateStyle.setDataFormat(createHelper.createDataFormat().getFormat("dd-MM-yyyy"));
			dateStyle.setBorderBottom(BorderStyle.THIN);
			dateStyle.setBorderTop(BorderStyle.THIN);
			dateStyle.setBorderLeft(BorderStyle.THIN);
			dateStyle.setBorderRight(BorderStyle.THIN);

			CellStyle textStyle = workbook.createCellStyle();
			textStyle.setBorderBottom(BorderStyle.THIN);
			textStyle.setBorderTop(BorderStyle.THIN);
			textStyle.setBorderLeft(BorderStyle.THIN);
			textStyle.setBorderRight(BorderStyle.THIN);

			// Create the font
			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8); // size 8
			font.setFontName("Arial");

			CellStyle numberStyle = workbook.createCellStyle();
			// numberStyle.setDataFormat(createHelper.createDataFormat().getFormat("0.000"));
			numberStyle.setBorderBottom(BorderStyle.THIN);
			numberStyle.setBorderTop(BorderStyle.THIN);
			numberStyle.setBorderLeft(BorderStyle.THIN);
			numberStyle.setBorderRight(BorderStyle.THIN);
			numberStyle.setFont(font);
			// --- End of Style Definitions ---

			int startRow = 9;

			if (!reportList.isEmpty()) {
				for (int i = 0; i < reportList.size(); i++) {
					//CBUAE_BRF1_1_Summary_Entity record = dataList.get(i);
					Map<String, Object> record=reportList .get(i);
					System.out.println("rownumber=" + startRow + i);
					Row row = sheet.getRow(startRow + i);
					if (row == null) {
						row = sheet.createRow(startRow + i);
					}

					// row10 // Column 4:
					Cell cell5 = row.createCell(4);
					/*if (getVal(record, "R0020AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0020AverageQualify", Number.class).doubleValue());*/
					if (getVal(record, "R0020AverageQualify", Number.class) != null) {
							cell5.setCellValue(getVal(record, "R0020AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row11
					row = sheet.getRow(10);
					cell5 = row.createCell(4);
					if (getVal(record, "R0030AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0030AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row12
					row = sheet.getRow(11);
					cell5 = row.createCell(4);
					if (getVal(record, "R0040AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0040AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row13
					row = sheet.getRow(12);
					cell5 = row.createCell(4);
					if (getVal(record, "R0050AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0050AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row14
					row = sheet.getRow(13);
					cell5 = row.createCell(4);
					if (getVal(record, "R0060AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0060AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row15 — skipped

					// row16
					row = sheet.getRow(15);
					cell5 = row.createCell(4);
					if (getVal(record, "R0080AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0080AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row17
					row = sheet.getRow(16);
					cell5 = row.createCell(4);
					if (getVal(record, "R0090AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0090AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row18
					row = sheet.getRow(17);
					cell5 = row.createCell(4);
					if (getVal(record, "R0100AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0100AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row19
					row = sheet.getRow(18);
					cell5 = row.createCell(4);
					if (getVal(record, "R0110AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0110AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row20
					row = sheet.getRow(19);
					cell5 = row.createCell(4);
					if (getVal(record, "R0120AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0120AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row21 — skipped

					// row22
					row = sheet.getRow(21);
					cell5 = row.createCell(4);
					if (getVal(record, "R0140AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0140AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row23
					row = sheet.getRow(22);
					cell5 = row.createCell(4);
					if (getVal(record, "R0150AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0150AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row24
					row = sheet.getRow(23);
					cell5 = row.createCell(4);
					if (getVal(record, "R0160AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0160AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row25
					row = sheet.getRow(24);
					cell5 = row.createCell(4);
					if (getVal(record, "R0170AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0170AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row26
					row = sheet.getRow(25);
					cell5 = row.createCell(4);
					if (getVal(record, "R0180AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0180AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row27 — skipped

					// row28
					row = sheet.getRow(27);
					cell5 = row.createCell(4);
					if (getVal(record, "R0200AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0200AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row29
					row = sheet.getRow(28);
					cell5 = row.createCell(4);
					if (getVal(record, "R0210AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0210AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row30
					row = sheet.getRow(29);
					cell5 = row.createCell(4);
					if (getVal(record, "R0220AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0220AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row31
					row = sheet.getRow(30);
					cell5 = row.createCell(4);
					if (getVal(record, "R0230AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0230AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row32
					row = sheet.getRow(31);
					cell5 = row.createCell(4);
					if (getVal(record, "R0240AverageQualify", Number.class) != null) {
						cell5.setCellValue(getVal(record, "R0240AverageQualify", Number.class).doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

				}

				workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			} else {
				System.out.println("No Trade Market Risk data found to generate the Excel file.");
			}

			// Write the final workbook content to the in-memory stream.
			workbook.write(out);

			logger.info("Service: Excel data successfully written to memory buffer ({} bytes).", out.size());

			// audit
			ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
			if (attrs != null) {
				HttpServletRequest request = attrs.getRequest();
				String userid = (String) request.getSession().getAttribute("USERID");
				auditService.createBusinessAudit(userid, "DOWNLOAD", "BRF1_12_SUMMARY", null,
						"CBUAE_BRF1_12_SUMMARYTABLE");
			}

			return out.toByteArray();
		}
	}

	public byte[] getBRF1_12ExcelARCHIVAL(String filename, String reportId, String fromdate, String todate,
			String currency, String dtltype, String type, String version) throws Exception {
		logger.info("Service: Starting Archival Excel generation process in memory.");
		if (type.equals("ARCHIVAL") & version != null) {

		}
		List<CBUAE_BRF1_12_Archival_Summary_Entity> dataList = BRF1_12_Archival_Summary_Repo
				.getdatabydateListarchival(dateformat.parse(todate), version);
		if (dataList.isEmpty()) {
			logger.warn("Service: No data found for BRF1.3 report. Returning empty result.");
			return new byte[0];
		}
		String templateDir = env.getProperty("output.exportpathtemp");
		String templateFileName = filename;
		System.out.println(filename);
		Path templatePath = Paths.get(templateDir, templateFileName);
		System.out.println(templatePath);

		logger.info("Service: Attempting to load template from path: {}", templatePath.toAbsolutePath());

		if (!Files.exists(templatePath)) {
			// This specific exception will be caught by the controller.
			throw new FileNotFoundException("Template file not found at: " + templatePath.toAbsolutePath());
		}
		if (!Files.isReadable(templatePath)) {
			// A specific exception for permission errors.
			throw new SecurityException(
					"Template file exists but is not readable (check permissions): " + templatePath.toAbsolutePath());
		}

		// This try-with-resources block is perfect. It guarantees all resources are
		// closed automatically.
		try (InputStream templateInputStream = Files.newInputStream(templatePath);
				Workbook workbook = WorkbookFactory.create(templateInputStream);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {

			Sheet sheet = workbook.getSheetAt(0);

			// --- Style Definitions ---
			CreationHelper createHelper = workbook.getCreationHelper();

			CellStyle dateStyle = workbook.createCellStyle();
			dateStyle.setDataFormat(createHelper.createDataFormat().getFormat("dd-MM-yyyy"));
			dateStyle.setBorderBottom(BorderStyle.THIN);
			dateStyle.setBorderTop(BorderStyle.THIN);
			dateStyle.setBorderLeft(BorderStyle.THIN);
			dateStyle.setBorderRight(BorderStyle.THIN);

			CellStyle textStyle = workbook.createCellStyle();
			textStyle.setBorderBottom(BorderStyle.THIN);
			textStyle.setBorderTop(BorderStyle.THIN);
			textStyle.setBorderLeft(BorderStyle.THIN);
			textStyle.setBorderRight(BorderStyle.THIN);

			// Create the font
			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8); // size 8
			font.setFontName("Arial");

			CellStyle numberStyle = workbook.createCellStyle();
			// numberStyle.setDataFormat(createHelper.createDataFormat().getFormat("0.000"));
			numberStyle.setBorderBottom(BorderStyle.THIN);
			numberStyle.setBorderTop(BorderStyle.THIN);
			numberStyle.setBorderLeft(BorderStyle.THIN);
			numberStyle.setBorderRight(BorderStyle.THIN);
			numberStyle.setFont(font);
			// --- End of Style Definitions ---

			int startRow = 9;

			if (!dataList.isEmpty()) {
				for (int i = 0; i < dataList.size(); i++) {
					CBUAE_BRF1_12_Archival_Summary_Entity record = dataList.get(i);
					System.out.println("rownumber=" + startRow + i);
					Row row = sheet.getRow(startRow + i);
					if (row == null) {
						row = sheet.createRow(startRow + i);
					}

					// row10 // Column 4:
					Cell cell5 = row.createCell(4);
					if (record.getR0020AverageQualify() != null) {
						cell5.setCellValue(record.getR0020AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row11
					row = sheet.getRow(10);
					cell5 = row.createCell(4);
					if (record.getR0030AverageQualify() != null) {
						cell5.setCellValue(record.getR0030AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row12
					row = sheet.getRow(11);
					cell5 = row.createCell(4);
					if (record.getR0040AverageQualify() != null) {
						cell5.setCellValue(record.getR0040AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row13
					row = sheet.getRow(12);
					cell5 = row.createCell(4);
					if (record.getR0050AverageQualify() != null) {
						cell5.setCellValue(record.getR0050AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row14
					row = sheet.getRow(13);
					cell5 = row.createCell(4);
					if (record.getR0060AverageQualify() != null) {
						cell5.setCellValue(record.getR0060AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row15 — skipped

					// row16
					row = sheet.getRow(15);
					cell5 = row.createCell(4);
					if (record.getR0080AverageQualify() != null) {
						cell5.setCellValue(record.getR0080AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row17
					row = sheet.getRow(16);
					cell5 = row.createCell(4);
					if (record.getR0090AverageQualify() != null) {
						cell5.setCellValue(record.getR0090AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row18
					row = sheet.getRow(17);
					cell5 = row.createCell(4);
					if (record.getR0100AverageQualify() != null) {
						cell5.setCellValue(record.getR0100AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row19
					row = sheet.getRow(18);
					cell5 = row.createCell(4);
					if (record.getR0110AverageQualify() != null) {
						cell5.setCellValue(record.getR0110AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row20
					row = sheet.getRow(19);
					cell5 = row.createCell(4);
					if (record.getR0120AverageQualify() != null) {
						cell5.setCellValue(record.getR0120AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row21 — skipped

					// row22
					row = sheet.getRow(21);
					cell5 = row.createCell(4);
					if (record.getR0140AverageQualify() != null) {
						cell5.setCellValue(record.getR0140AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row23
					row = sheet.getRow(22);
					cell5 = row.createCell(4);
					if (record.getR0150AverageQualify() != null) {
						cell5.setCellValue(record.getR0150AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row24
					row = sheet.getRow(23);
					cell5 = row.createCell(4);
					if (record.getR0160AverageQualify() != null) {
						cell5.setCellValue(record.getR0160AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row25
					row = sheet.getRow(24);
					cell5 = row.createCell(4);
					if (record.getR0170AverageQualify() != null) {
						cell5.setCellValue(record.getR0170AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row26
					row = sheet.getRow(25);
					cell5 = row.createCell(4);
					if (record.getR0180AverageQualify() != null) {
						cell5.setCellValue(record.getR0180AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row27 — skipped

					// row28
					row = sheet.getRow(27);
					cell5 = row.createCell(4);
					if (record.getR0200AverageQualify() != null) {
						cell5.setCellValue(record.getR0200AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row29
					row = sheet.getRow(28);
					cell5 = row.createCell(4);
					if (record.getR0210AverageQualify() != null) {
						cell5.setCellValue(record.getR0210AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row30
					row = sheet.getRow(29);
					cell5 = row.createCell(4);
					if (record.getR0220AverageQualify() != null) {
						cell5.setCellValue(record.getR0220AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row31
					row = sheet.getRow(30);
					cell5 = row.createCell(4);
					if (record.getR0230AverageQualify() != null) {
						cell5.setCellValue(record.getR0230AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

					// row32
					row = sheet.getRow(31);
					cell5 = row.createCell(4);
					if (record.getR0240AverageQualify() != null) {
						cell5.setCellValue(record.getR0240AverageQualify().doubleValue());
						cell5.setCellStyle(numberStyle);
					} else {
						cell5.setCellValue("");
						cell5.setCellStyle(textStyle);
					}

				}

				workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			} else {
				System.out.println("No Trade Market Risk data found to generate the Excel file.");
			}

			// Write the final workbook content to the in-memory stream.
			workbook.write(out);

			logger.info("Service: Excel data successfully written to memory buffer ({} bytes).", out.size());

			// audit
			ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
			if (attrs != null) {
				HttpServletRequest request = attrs.getRequest();
				String userid = (String) request.getSession().getAttribute("USERID");
				auditService.createBusinessAudit(userid, "DOWNLOAD", "BRF1_12_SUMMARY", null,
						"CBUAE_BRF1_12_SUMMARYTABLE");
			}

			return out.toByteArray();
		}
	}

	public byte[] getBRF1_12DetailExcel(String filename, String fromdate, String todate, String currency,
			String dtltype, String type, String version) {
		try {
			logger.info("Generating Excel for BRF1_12 Details...");
			System.out.println("came to Detail download service");
			/*
			 * if (type.equals("ARCHIVAL") & version != null) { byte[] ARCHIVALreport =
			 * getBRF1_12DetailExcelARCHIVAL(filename, fromdate, todate, currency, dtltype,
			 * type, version); return ARCHIVALreport; }
			 */

			XSSFWorkbook workbook = new XSSFWorkbook();
			XSSFSheet sheet = workbook.createSheet("BRF1_12Details");

			// Common border style
			BorderStyle border = BorderStyle.THIN;

			// Header style (left aligned)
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

			// Right-aligned header style for ACCT BALANCE
			CellStyle rightAlignedHeaderStyle = workbook.createCellStyle();
			rightAlignedHeaderStyle.cloneStyleFrom(headerStyle);
			rightAlignedHeaderStyle.setAlignment(HorizontalAlignment.RIGHT);

			// Default data style (left aligned)
			CellStyle dataStyle = workbook.createCellStyle();
			dataStyle.setAlignment(HorizontalAlignment.LEFT);
			dataStyle.setBorderTop(border);
			dataStyle.setBorderBottom(border);
			dataStyle.setBorderLeft(border);
			dataStyle.setBorderRight(border);

			// ACCT BALANCE style (right aligned with 3 decimals)
			CellStyle balanceStyle = workbook.createCellStyle();
			balanceStyle.setAlignment(HorizontalAlignment.RIGHT);
			balanceStyle.setDataFormat(workbook.createDataFormat().getFormat("0.000"));
			balanceStyle.setBorderTop(border);
			balanceStyle.setBorderBottom(border);
			balanceStyle.setBorderLeft(border);
			balanceStyle.setBorderRight(border);

			// Header row
			String[] headers = { "CUST ID", "ACCT NO", "ACCT NAME", "ACCT BALANCE", "ROWID", "COLUMNID",
					"REPORT_DATE" };

			XSSFRow headerRow = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = headerRow.createCell(i);
				cell.setCellValue(headers[i]);

				if (i == 3) { // ACCT BALANCE
					cell.setCellStyle(rightAlignedHeaderStyle);
				} else {
					cell.setCellStyle(headerStyle);
				}

				sheet.setColumnWidth(i, 5000);
			}

			// Get data
			Date parsedToDate = new SimpleDateFormat("dd/MM/yyyy").parse(todate);
			//List<CBUAE_BRF1_12_Detail_Entity> reportData = BRF1_12_DETAIL_Repo.getListbydate(parsedToDate);
			List<Map<String, Object>> reportData = new ArrayList<Map<String, Object>>();
			String sql = "SELECT * FROM CBUAE_BRF1_1_DETAILTABLE " + "WHERE REPORT_DATE = ? ";
			reportData = jdbcTemplate.queryForList(sql, parsedToDate);
			if (reportData != null && !reportData.isEmpty()) {
				int rowIndex = 1;
				for (Map<String, Object> item : reportData) {
					XSSFRow row = sheet.createRow(rowIndex++);

					row.createCell(0).setCellValue(getVal(item, "CUST_ID", String.class));
					row.createCell(1).setCellValue(getVal(item, "ACCT_NUMBER", String.class));
					row.createCell(2).setCellValue(getVal(item, "ACCT_NAME", String.class));

					// ACCT BALANCE (right aligned, 3 decimal places)
					Cell balanceCell = row.createCell(3);
					if (getVal(item, "ACCT_BALANCE_IN_AED", Number.class) != null) {
						balanceCell.setCellValue(getVal(item, "ACCT_BALANCE_IN_AED", Number.class).doubleValue());
					} else {
						balanceCell.setCellValue(0.000);
					}
					balanceCell.setCellStyle(balanceStyle);

					row.createCell(4).setCellValue(getVal(item, "ROW_ID", String.class));
					row.createCell(5).setCellValue(getVal(item, "COLUMN_ID", String.class));
					row.createCell(6)
					.setCellValue(getVal(item, "REPORT_DATE", Date.class) != null
					? new SimpleDateFormat("dd-MM-yyyy").format(getVal(item, "REPORT_DATE", Date.class))
									: "");

					// Apply data style for all other cells
					for (int j = 0; j < 7; j++) {
						if (j != 3) {
							row.getCell(j).setCellStyle(dataStyle);
						}
					}
				}
			} else {
				logger.info("No data found for BRF1_12 — only header will be written.");
			}

			// Write to byte[]
			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			workbook.write(bos);
			workbook.close();

			logger.info("Excel generation completed with {} row(s).", reportData != null ? reportData.size() : 0);

			// audit
			ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
			if (attrs != null) {
				HttpServletRequest request = attrs.getRequest();
				String userid = (String) request.getSession().getAttribute("USERID");
				auditService.createBusinessAudit(userid, "DOWNLOAD", "BRF1_12_DETAIL", null,
						"CBUAE_BRF1_12_DETAILTABLE");
			}

			return bos.toByteArray();

		} catch (Exception e) {
			logger.error("Error generating BRF1_12 Excel", e);
			return new byte[0];
		}

	}

	
	
	public ModelAndView getViewOrEditPage(String acctNo, String formMode, String reportDate) {
		ModelAndView mv = new ModelAndView("BRF/BRF1_12");
		try {
			if (acctNo != null) {
				// CBUAE_BRF1_1_Detail_Entity brf1Entity =
				// BRF1_1_DETAIL_Repo.findByAcctNumber(acctNo);
				System.out.println("Report Date : " + reportDate);
				SimpleDateFormat inputFormat = new SimpleDateFormat("dd-MM-yyyy");
				Date date = inputFormat.parse(reportDate);
				String finalDateString = dateformat.format(date);

				// CBUAE_BRF1_1_Detail_Entity existing =
				// BRF1_1_DETAIL_Repo.findByAcctNumber(acctNo);
				Map<String, Object> existing;
				String sql = "SELECT *  FROM CBUAE_BRF1_12_DETAILTABLE  WHERE report_date = ? AND ACCT_NUMBER = ? ";
				existing = jdbcTemplate.queryForMap(sql, finalDateString, acctNo);
				if (existing != null && getVal(existing, "REPORT_DATE", Date.class) != null) {
					String formattedDate = new SimpleDateFormat("dd/MM/yyyy")
							.format(getVal(existing, "REPORT_DATE", Date.class));
					mv.addObject("asondate", formattedDate);
				}
				mv.addObject("BRF1.12", existing);
			}
		} catch (Exception e) {
			logger.error("Error updating detail record", e);
			e.printStackTrace();
		}
		mv.addObject("displaymode", "edit");
		mv.addObject("formmode", formMode != null ? formMode : "edit");
		return mv;

	}
	    
	    @Autowired
		private JdbcTemplate jdbcTemplate;
	    

	    @Transactional
		public ResponseEntity<?> updateDetailEdit(HttpServletRequest request) {
			try {
				
				  String custId = request.getParameter("custId");
				String acctNo = request.getParameter("acctNumber");
				String balanceStr = request.getParameter("acctBalanceInAed");
				String acctName = request.getParameter("acctName");
				String reportDateStr = request.getParameter("reportDate");

				logger.info("Received update for ACCT_NO: {}", acctNo);

				SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
				Date date = inputFormat.parse(reportDateStr);
		        String finalDateString = dateformat.format(date);
		        
				//CBUAE_BRF1_1_Detail_Entity existing = BRF1_1_DETAIL_Repo.findByAcctNumber(acctNo);
				Map<String, Object> existing;
				String sql = "SELECT *  FROM CBUAE_BRF1_12_DETAILTABLE  WHERE report_date = ? AND ACCT_NUMBER = ? ";
				existing = jdbcTemplate.queryForMap(sql, finalDateString,acctNo);
				
				if (existing == null) {
					logger.warn("No record found for ACCT_NO: {}", acctNo);
					return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Record not found for update.");
				}

				boolean isChanged = false;

				/*
				 * if (acctName != null && !acctName.isEmpty()) { if (existing.getAcctName() ==
				 * null || !existing.getAcctName().equals(acctName)) {
				 * existing.setAcctName(acctName); isChanged = true;
				 * logger.info("Account name updated to {}", acctName); } } if (balanceStr !=
				 * null && !balanceStr.isEmpty()) { BigDecimal newBalance = new
				 * BigDecimal(balanceStr); if (existing.getAcctBalanceInAed() == null ||
				 * existing.getAcctBalanceInAed().compareTo(newBalance) != 0) {
				 * existing.setAcctBalanceInAed(newBalance); isChanged = true;
				 * logger.info("Provision updated to {}", newBalance); } }
				 */
				BigDecimal updateBalance = null;
				int rowsAffected = 0;
				if (balanceStr != null && !balanceStr.isEmpty()) {
					BigDecimal newBalance = new BigDecimal(balanceStr);
					if (getVal(existing, "AcctBalanceInAed", BigDecimal.class) == null
							||getVal(existing, "AcctBalanceInAed", BigDecimal.class).compareTo(newBalance.setScale(3, RoundingMode.HALF_UP)) != 0) {
						updateBalance = newBalance;
						isChanged = true;
						logger.info("Provision updated to {}", newBalance);
					}
				}
				if (isChanged) {
					sql = "UPDATE CBUAE_BRF1_12_DETAILTABLE SET ACCT_BALANCE_IN_AED = ? WHERE REPORT_DATE = ? AND ACCT_NUMBER = ? ";
	                rowsAffected = jdbcTemplate.update(sql,updateBalance, finalDateString,acctNo);
	                System.out.println("Detail Table rows update : "+rowsAffected);
	                sql = "UPDATE CBUAE_BRF1_12_SUMMARYTABLE SET ENTITY_FLG = 'N' WHERE REPORT_DATE = ?";
	                rowsAffected = jdbcTemplate.update(sql, finalDateString);
	                System.out.println("Summary Table rows update : "+rowsAffected);
					logger.info("Record updated successfully for account {}", acctNo);

					// Format date for procedure
					String formattedDate = new SimpleDateFormat("dd-MM-yyyy")
							.format(new SimpleDateFormat("yyyy-MM-dd").parse(reportDateStr));

					// Run summary procedure after commit
					TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
						@Override
						public void afterCommit() {
							try {
								logger.info("Transaction committed — calling CBUAE_BRF1_12_SUMMARY_PROCEDURE({})",
										formattedDate);
								jdbcTemplate.update("BEGIN CBUAE_BRF1_12_SUMMARY_PROCEDURE(?); END;", formattedDate);
								logger.info("Procedure executed successfully after commit.");
							} catch (Exception e) {
								logger.error("Error executing procedure after commit", e);
							}
						}
					});

					return ResponseEntity.ok("Record updated successfully!");
				} else {
					logger.info("No changes detected for ACCT_NO: {}", acctNo);
					return ResponseEntity.ok("No changes were made.");
				}

			} catch (Exception e) {
				logger.error("Error updating BRF1_12 record", e);
				return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
						.body("Error updating record: " + e.getMessage());
			}
		}
}
