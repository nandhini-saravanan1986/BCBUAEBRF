package com.bornfire.brf.services;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.transaction.Transactional;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.web.servlet.ModelAndView;

@Service
public class CBUAE_BRF5_2_ReportService {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF5_2_ReportService.class);

	// Check these against the @Table names in your 5.2 entities
	private static final String SUMMARY1 = "CBUAE_BRF5_2_SUMMARYTABLE1";
	private static final String ARCH_SUMMARY1 = "CBUAE_BRF5_2_ARCHIVALTABLE_SUMMARY1";
	private static final String DETAIL = "CBUAE_BRF5_2_DETAILTABLE";
	private static final String ARCH_DETAIL = "CBUAE_BRF5_2_ARCHIVALTABLE_DETAIL";
	private static final String PROCEDURE = "CBUAE_BRF5_2_SUMMARY_PROCEDURE";

	// One account can have many rows, so a record is identified by all of these
	private static final String RECORD_KEY = " WHERE TRUNC(REPORT_DATE) = ? AND ACCT_NUMBER = ?"
			+ " AND ROW_ID = ? AND COLUMN_ID = ?";

	// Same page size as the Previous/Next links in BRF5_2.html
	private static final int PAGE_SIZE = 100;

	// Excel columns D to AE, in this order (same names as the screen)
	private static final String[] EXCEL_FIELDS = {
			"OUTSTANDING_AMOUNT",
			"STAGE1_AMOUNT",
			"STAGE2_AMOUNT",
			"STAGE3A_AMOUNT",
			"STAGE3B_AMOUNT",
			"STAGE3C_AMOUNT",
			"POCI_AMOUNT",
			"STAGE1_PROVISION",
			"STAGE2_PROVISION",
			"STAGE3A_PROVISION",
			"STAGE3B_PROVISION",
			"STAGE3C_PROVISION",
			"POCI_PROVISION",
			"PROVISION_INT_FEES_90DPD",
			"LEGACY_INTEREST_SUSPENSE",
			"CURRENT_AMOUNT",
			"DUE_LT_30",
			"DUE_31_90",
			"DUE_91_120",
			"DUE_121_180",
			"DUE_181_365",
			"DUE_OVER_365",
			"TOTAL_PAST_DUES",
			"NEW_STAGE3_LOAN_COUNT",
			"NEW_STAGE3_LOAN_AMOUNT",
			"NEW_STAGE3_PROVISION",
			"MONTH_PROVISION_INT_FEES",
			"PERFORMING_ACCOUNT_COUNT" };

	@Autowired
	private Environment env;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	// ---------------------------------------------------------------- Summary view

	public ModelAndView getBRF5_2View(String reportId, String fromdate, String todate, String currency, String dtltype,
			Pageable pageable, String type, String version) {

		List<Map<String, Object>> reportList = getSummary(todate, type, version);
		logger.info("BRF5_2 view: type={}, version={}, todate={}, rows={}", type, version, todate, reportList.size());

		ModelAndView mv = new ModelAndView("BRF/BRF5_2");
		mv.addObject("reportsummary", reportList);
		mv.addObject("displaymode", "summary");
		return mv;
	}

	/**
	 * Totals come from the summary table. Cells that the summary table does not hold
	 * are filled from the detail table, with the same SUM / COUNT as the procedure.
	 */
	private List<Map<String, Object>> getSummary(String todate, String type, String version) {
		boolean archival = isArchival(type, version);
		String sql = "SELECT * FROM " + (archival ? ARCH_SUMMARY1 : SUMMARY1) + " WHERE TRUNC(REPORT_DATE) = ?"
				+ (archival ? " AND REPORT_VERSION = ?" : "");
		Object[] params = archival ? new Object[] { toDate(todate), version } : new Object[] { toDate(todate) };

		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, params);
		List<Map<String, Object>> result = new ArrayList<>();
		if (rows.isEmpty()) {
			return result;
		}

		Map<String, Object> record = new LinkedCaseInsensitiveMap<>();
		record.putAll(rows.get(0));
		// putIfAbsent: a value already in the summary table is never overwritten
		getDetailValues(archival, params).forEach(record::putIfAbsent);
		result.add(record);
		return result;
	}

	/** Builds R0020_STAGE1_AMOUNT style values from the detail table. */
	private Map<String, Object> getDetailValues(boolean archival, Object[] params) {
		Map<String, Object> values = new LinkedCaseInsensitiveMap<>();

		// Start every cell at 0, as the procedure does (0340 is a heading row)
		for (int row = 10; row <= 610; row += 10) {
			String code = String.format("%04d", row);
			if (row == 340 || segmentName(code) == null) {
				continue;
			}
			for (String field : EXCEL_FIELDS) {
				values.put("R" + code + "_" + field, BigDecimal.ZERO);
			}
		}

		String sql = "SELECT ROW_ID, COLUMN_ID,"
				+ " ROUND(ABS(NVL(SUM(ACCT_BALANCE_IN_AED) / 1000, 0))) AS AMOUNT,"
				+ " COUNT(DISTINCT ACCT_NUMBER) AS ACCOUNTS"
				+ " FROM " + (archival ? ARCH_DETAIL : DETAIL) + " WHERE TRUNC(REPORT_DATE) = ?"
				+ (archival ? " AND DATA_ENTRY_VERSION = ?" : "") + " GROUP BY ROW_ID, COLUMN_ID";

		for (Map<String, Object> item : jdbcTemplate.queryForList(sql, params)) {
			String rowId = String.valueOf(item.get("ROW_ID"));
			String columnId = String.valueOf(item.get("COLUMN_ID"));
			if (!columnId.matches("C\\d{4}")) {
				continue;
			}
			// C0010 is the first field, C0020 the second ... C0280 the last
			int index = Integer.parseInt(columnId.substring(1)) / 10 - 1;
			if (index < 0 || index >= EXCEL_FIELDS.length) {
				continue;
			}
			String key = rowId + "_" + EXCEL_FIELDS[index];
			if (values.containsKey(key)) {
				// 0240 and 0280 are account counts, the rest are amounts
				boolean count = "C0240".equals(columnId) || "C0280".equals(columnId);
				values.put(key, item.get(count ? "ACCOUNTS" : "AMOUNT"));
			}
		}
		return values;
	}

	// ---------------------------------------------------------------- Detail view

	public ModelAndView getBRF5_2currentDtl(String reportId, String fromdate, String todate, String currency,
			String dtltype, Pageable pageable, String filter, String type, String version) {

		// The page links send the row offset (0, 100, 200 ...), not the page number
		int offset = pageable.getPageNumber();
		ModelAndView mv = new ModelAndView("BRF/BRF5_2");

		boolean archival = isArchival(type, version);
		String table = archival ? ARCH_DETAIL : DETAIL;

		StringBuilder where = new StringBuilder(" WHERE TRUNC(REPORT_DATE) = ?");
		List<Object> params = new ArrayList<>();
		params.add(toDate(todate));

		if (archival) {
			where.append(" AND DATA_ENTRY_VERSION = ?");
			params.add(version);
		}

		String[] parts = filter != null ? filter.split(",") : new String[0];
		boolean cellClick = parts.length >= 2;
		if (cellClick) {
			where.append(" AND ROW_ID = ? AND COLUMN_ID = ?");
			params.add(parts[0]);
			params.add(parts[1]);
		}

		String sql = "SELECT * FROM " + table + where;

		if (!cellClick) {
			Integer total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table + where, Integer.class,
					params.toArray());
			mv.addObject("totalPages", (int) Math.ceil((double) total / PAGE_SIZE));
			mv.addObject("pagination", "YES");

			sql += " ORDER BY ACCT_NUMBER, ROW_ID, COLUMN_ID OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
			params.add(offset);
			params.add(PAGE_SIZE);
		}

		List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, params.toArray());
		logger.info("BRF5_2 detail: table={}, version={}, rows={}", table, version, rows.size());

		mv.addObject("reportdetails", rows);
		mv.addObject("reportmaster12", rows);
		mv.addObject("displaymode", "Details");
		mv.addObject("currentPage", offset);
		mv.addObject("reportsflag", "reportsflag");
		mv.addObject("menu", reportId);
		mv.addObject("reportid", reportId);
		mv.addObject("todate", todate);
		mv.addObject("fromdate", fromdate);
		mv.addObject("type", type);
		mv.addObject("version", version);
		return mv;
	}

	// ---------------------------------------------------------------- Summary Excel

	public byte[] getBRF5_2Excel(String filename, String reportId, String fromdate, String todate, String currency,
			String dtltype, String type, String version) throws Exception {

		List<Map<String, Object>> reportList = getSummary(todate, type, version);
		logger.info("BRF5_2 summary excel: type={}, version={}, todate={}, rows={}", type, version, todate,
				reportList.size());

		if (reportList.isEmpty()) {
			return new byte[0];
		}

		Path templatePath = Paths.get(env.getProperty("output.exportpathtemp"), filename);
		if (!Files.exists(templatePath)) {
			throw new FileNotFoundException("Template file not found at: " + templatePath.toAbsolutePath());
		}
		if (!Files.isReadable(templatePath)) {
			throw new SecurityException(
					"Template file exists but is not readable (check permissions): " + templatePath.toAbsolutePath());
		}

		try (InputStream in = Files.newInputStream(templatePath);
				Workbook workbook = WorkbookFactory.create(in);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {

			Sheet sheet = workbook.getSheetAt(0);

			CellStyle textStyle = borderedStyle(workbook);
			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8);
			font.setFontName("Arial");
			CellStyle numberStyle = borderedStyle(workbook);
			numberStyle.setFont(font);

			Map<String, Object> record = reportList.get(0);

			writeBRF5_2Rows(sheet, record, numberStyle, textStyle);

			workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			workbook.write(out);
			return out.toByteArray();
		}
	}

	// Finds each row by its ROW code (0010, 0020 ...) in column A, B or C of the template.
	// Segment name = code column + 2, the 28 values start at code column + 3, same order as the screen.
	private void writeBRF5_2Rows(Sheet sheet, Map<String, Object> record, CellStyle numberStyle,
			CellStyle textStyle) {
		DataFormatter formatter = new DataFormatter();
		int written = 0;
		int valuesWritten = 0;

		for (Row row : sheet) {
			int codeColumn = -1;
			String code = null;
			for (int c = 0; c < 3 && code == null; c++) {
				String text = formatter.formatCellValue(row.getCell(c)).trim();
				if (text.matches("\\d{1,4}")) {
					String candidate = String.format("%04d", Integer.parseInt(text));
					if (segmentName(candidate) != null) {
						code = candidate;
						codeColumn = c;
					}
				}
			}
			if (code == null) {
				continue;
			}

			Cell nameCell = row.getCell(codeColumn + 2, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
			if (formatter.formatCellValue(nameCell).trim().isEmpty()) {
				nameCell.setCellValue(segmentName(code));
			}

			for (int i = 0; i < EXCEL_FIELDS.length; i++) {
				Object value = record.get("R" + code + "_" + EXCEL_FIELDS[i]);
				Cell cell = row.getCell(codeColumn + 3 + i, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
				if (cell.getCellType() == Cell.CELL_TYPE_FORMULA) {
					if (value == null) {
						continue; // nothing on screen: keep the template formula
					}
					cell.setCellFormula(null); // screen value wins over the template formula
				}
				// keep the template's colour and border; use our style only if the cell has none
				boolean unstyled = cell.getCellStyle().getIndex() == 0;
				if (value instanceof Number) {
					cell.setCellValue(((Number) value).doubleValue());
					if (unstyled) {
						cell.setCellStyle(numberStyle);
					}
					valuesWritten++;
				} else {
					cell.setCellValue(value == null ? "" : value.toString());
					if (unstyled) {
						cell.setCellStyle(textStyle);
					}
				}
			}
			written++;
		}

		logger.info("BRF5_2 excel: sheet={}, rows matched={}, numbers written={}", sheet.getSheetName(), written,
				valuesWritten);
		if (written == 0) {
			logger.warn("BRF5_2 excel: no ROW codes found in columns A-C of the template");
		}
	}

	private String segmentName(String code) {
		switch (code) {
		case "0010":
			return "Corporate by Asset Classes";
		case "0020":
			return "Federal Government";
		case "0030":
			return "Non Commercial entities (Federal Govt)";
		case "0040":
			return "Emirates Governments";
		case "0050":
			return "Non-commercial entities (Emirates Govt)";
		case "0060":
			return "GREs (Govt ownership >50%)";
		case "0070":
			return "Foreign Governments";
		case "0080":
			return "Corporate with Govt ownership <50%";
		case "0090":
			return "Other Corporates";
		case "0100":
			return "High Net Worth Individuals";
		case "0110":
			return "SMEs";
		case "0120":
			return "Trade Bills - Gov & Public Sector (excluding GREs)";
		case "0130":
			return "Trade Bills - Foreign Governments";
		case "0140":
			return "Trade Bills - GREs (Govt ownership of more than 50%)";
		case "0150":
			return "Trade Bills - Private Sector (Corporate)";
		case "0160":
			return "Trade Bills - Private Sector (SMEs)";
		case "0170":
			return "Individuals by products-Aggregate";
		case "0180":
			return "Personal consumer loans";
		case "0190":
			return "Car loans";
		case "0200":
			return "Overdraft";
		case "0210":
			return "Credit card outstanding";
		case "0220":
			return "Refinanced Govt Housing Loans";
		case "0230":
			return "Other Real Estate/ housing loans";
		case "0240":
			return "Loans against shares to individuals";
		case "0250":
			return "Other loans to individuals";
		case "0260":
			return "Small business loans (Up to AED 2 Mln)";
		case "0270":
			return "Non Banking Financial Institutions";
		case "0280":
			return "Provision for Interest & Fees past due more than 90 days and legacy IIS for Corporate accounts";
		case "0290":
			return "Total Loan book";
		case "0300":
			return "Banks";
		case "0310":
			return "INVESTMENTS AND FINANCIAL ASSETS (BRF 1.1, item 5)";
		case "0320":
			return "Other Assets ( Refer to BRF -1, item 11)";
		case "0330":
			return "Unfunded Outstanding after CCF";
		case "0340":
			return "Economic Sectors";
		case "0350":
			return "Agriculture and Allied Activities";
		case "0360":
			return "Mining and quarrying";
		case "0370":
			return "Manufacturing";
		case "0380":
			return "Electricity, Gas and Water";
		case "0390":
			return "Electricity, gas & air-conditioning supply";
		case "0400":
			return "Water supply, sewerage, waste management and remediation activities";
		case "0410":
			return "Construction & real estate";
		case "0420":
			return "Construction";
		case "0430":
			return "Real Estate";
		case "0440":
			return "Wholesale and retail trade; repair of motor vehicles and motorcycles";
		case "0450":
			return "Transportation, Storage & Communication";
		case "0460":
			return "Transportation and storage";
		case "0470":
			return "Information and communications";
		case "0480":
			return "Hospitality";
		case "0490":
			return "Financial and Insurance activities";
		case "0500":
			return "Professional, scientific and technical activities";
		case "0510":
			return "Administrative and support service activities";
		case "0520":
			return "Public administration and defence and social security.";
		case "0530":
			return "Education";
		case "0540":
			return "Human health and social work activities";
		case "0550":
			return "Arts, entertainment and recreation";
		case "0560":
			return "Activities of extraterritorial organizations and bodies (supranational)";
		case "0570":
			return "Other service activities";
		case "0580":
			return "Government";
		case "0590":
			return "Loans to Individuals";
		case "0600":
			return "All others (cannot be more than 5% of total or form will be rejected).";
		case "0610":
			return "Total Loans & Advances (Gross)";
		default:
			return null;
		}
	}

	public byte[] getBRF5_2ExcelARCHIVAL(String filename, String reportId, String fromdate, String todate,
			String currency, String dtltype, String type, String version) throws Exception {
		return getBRF5_2Excel(filename, reportId, fromdate, todate, currency, dtltype, "ARCHIVAL", version);
	}

	// ---------------------------------------------------------------- Archival list

	public List<Object> getBRF5_2Archival() {
		List<Object> archivalList = new ArrayList<>();
		try {
			String sql = "SELECT REPORT_DATE, REPORT_VERSION FROM ("
					+ "SELECT DISTINCT REPORT_DATE, REPORT_VERSION FROM " + ARCH_SUMMARY1
					+ ") ORDER BY REPORT_DATE DESC, TO_NUMBER(REGEXP_SUBSTR(REPORT_VERSION, '[0-9]+')) ASC";

			archivalList = jdbcTemplate.query(sql, (rs, rowNum) -> new Object[] {
					rs.getObject("REPORT_DATE"),
					rs.getObject("REPORT_VERSION")
			});
		} catch (Exception e) {
			logger.error("Error fetching BRF5_2 archival data", e);
		}
		return archivalList;
	}

	// ---------------------------------------------------------------- Detail Excel

	public byte[] getBRF5_2DetailExcel(String filename, String fromdate, String todate, String currency, String dtltype,
			String type, String version) {
		try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet = workbook.createSheet("BRF5_2Details");

			CellStyle headerStyle = borderedStyle(workbook);
			Font headerFont = workbook.createFont();
			headerFont.setBold(true);
			headerFont.setFontHeightInPoints((short) 10);
			headerStyle.setFont(headerFont);
			headerStyle.setAlignment(HorizontalAlignment.LEFT);
			headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

			CellStyle rightHeaderStyle = workbook.createCellStyle();
			rightHeaderStyle.cloneStyleFrom(headerStyle);
			rightHeaderStyle.setAlignment(HorizontalAlignment.RIGHT);

			CellStyle dataStyle = borderedStyle(workbook);
			dataStyle.setAlignment(HorizontalAlignment.LEFT);

			CellStyle balanceStyle = borderedStyle(workbook);
			balanceStyle.setAlignment(HorizontalAlignment.RIGHT);
			balanceStyle.setDataFormat(workbook.createDataFormat().getFormat("0.000"));

			String[] headers = { "CUST ID", "ACCT NO", "ACCT NAME", "ACCT BALANCE", "ROWID", "COLUMNID",
					"REPORT_DATE" };
			String[] columns = { "CUST_ID", "ACCT_NUMBER", "ACCT_NAME", "ACCT_BALANCE_IN_AED", "ROW_ID",
					"COLUMN_ID", "REPORT_DATE" };

			Row headerRow = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = headerRow.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(i == 3 ? rightHeaderStyle : headerStyle);
				sheet.setColumnWidth(i, 5000);
			}

			boolean archival = isArchival(type, version);
			String sql = "SELECT * FROM " + (archival ? ARCH_DETAIL : DETAIL) + " WHERE TRUNC(REPORT_DATE) = ?"
					+ (archival ? " AND DATA_ENTRY_VERSION = ?" : "") + " ORDER BY ACCT_NUMBER, ROW_ID, COLUMN_ID";
			List<Map<String, Object>> data = archival ? jdbcTemplate.queryForList(sql, toDate(todate), version)
					: jdbcTemplate.queryForList(sql, toDate(todate));
			logger.info("BRF5_2 detail excel: type={}, version={}, todate={}, rows={}", type, version, todate,
					data.size());

			int rowIndex = 1;
			for (Map<String, Object> item : data) {
				Row row = sheet.createRow(rowIndex++);
				for (int i = 0; i < columns.length; i++) {
					Object value = item.get(columns[i]);
					Cell cell = row.createCell(i);
					if (i == 3) {
						cell.setCellValue(value == null ? 0.000 : ((Number) value).doubleValue());
						cell.setCellStyle(balanceStyle);
						continue;
					}
					if (value instanceof Date) {
						cell.setCellValue(new SimpleDateFormat("dd-MM-yyyy").format((Date) value));
					} else {
						cell.setCellValue(value == null ? "" : value.toString());
					}
					cell.setCellStyle(dataStyle);
				}
			}

			workbook.write(out);
			return out.toByteArray();

		} catch (Exception e) {
			logger.error("Error generating BRF5_2 detail Excel", e);
			return new byte[0];
		}
	}

	public byte[] getBRF5_2DetailExcelARCHIVAL(String filename, String fromdate, String todate, String currency,
			String dtltype, String type, String version) {
		return getBRF5_2DetailExcel(filename, fromdate, todate, currency, dtltype, "ARCHIVAL", version);
	}

	// ---------------------------------------------------------------- Edit / Update

	public ModelAndView getViewOrEditPage(String acctNo, String rowId, String columnId,
			String formMode, String reportDate) {
		ModelAndView mv = new ModelAndView("BRF/BRF5_2");
		LocalDate localDate = parseReportDate(reportDate);
		List<Map<String, Object>> list = jdbcTemplate.queryForList("SELECT * FROM " + DETAIL + RECORD_KEY,
				java.sql.Date.valueOf(localDate), acctNo, rowId, columnId);
		if (list.isEmpty()) {
			logger.warn("BRF5_2 detail record not found: acct={}, row={}, column={}", acctNo, rowId, columnId);
		}

		String todate = localDate.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH));
		mv.addObject("BRF5_2", list.isEmpty() ? new LinkedCaseInsensitiveMap<Object>() : list.get(0));
		mv.addObject("asondate", localDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
		mv.addObject("reportid", "BRF5_2");
		mv.addObject("acctNo", acctNo);
		mv.addObject("fromdate", todate);
		mv.addObject("todate", todate);
		mv.addObject("type", "BRF");
		mv.addObject("dtltype", "report");
		mv.addObject("displaymode", "edit");
		mv.addObject("formmode", formMode != null ? formMode : "edit");
		return mv;
	}

	@Transactional
	public ResponseEntity<?> updateDetailEdit(HttpServletRequest request) {
		try {
			String acctNo = request.getParameter("acctNumber");
			String rowId = request.getParameter("rowId");
			String columnId = request.getParameter("columnId");
			String balanceStr = request.getParameter("acctBalanceInAed");
			java.sql.Date reportDate = toDate(request.getParameter("reportDate"));
			logger.info("BRF5_2 update: acct={}, row={}, column={}, date={}", acctNo, rowId, columnId, reportDate);

			List<Map<String, Object>> found = jdbcTemplate.queryForList("SELECT * FROM " + DETAIL + RECORD_KEY,
					reportDate, acctNo, rowId, columnId);
			if (found.isEmpty()) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Record not found for update.");
			}

			if (balanceStr == null || balanceStr.isEmpty()) {
				return ResponseEntity.ok("No changes were made.");
			}
			BigDecimal newBalance = new BigDecimal(balanceStr).setScale(3, RoundingMode.HALF_UP);
			BigDecimal oldBalance = (BigDecimal) found.get(0).get("ACCT_BALANCE_IN_AED");
			if (oldBalance != null && oldBalance.compareTo(newBalance) == 0) {
				return ResponseEntity.ok("No changes were made.");
			}

			jdbcTemplate.update("UPDATE " + DETAIL + " SET ACCT_BALANCE_IN_AED = ?" + RECORD_KEY,
					newBalance, reportDate, acctNo, rowId, columnId);
			jdbcTemplate.update("UPDATE " + SUMMARY1 + " SET ENTITY_FLG = 'N' WHERE TRUNC(REPORT_DATE) = ?",
					reportDate);

			String procedureDate = new SimpleDateFormat("dd-MM-yyyy").format(reportDate);

			// Run the summary procedure after commit
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
				@Override
				public void afterCommit() {
					try {
						jdbcTemplate.update("BEGIN " + PROCEDURE + "(?); END;", procedureDate);
						logger.info("{}({}) executed.", PROCEDURE, procedureDate);
					} catch (Exception e) {
						logger.error("Error executing procedure after commit", e);
					}
				}
			});

			return ResponseEntity.ok("Record updated successfully!");

		} catch (Exception e) {
			logger.error("Error updating BRF5_2 record", e);
			TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body("Error updating record: " + e.getMessage());
		}
	}

	// ---------------------------------------------------------------- Helpers

	private boolean isArchival(String type, String version) {
		return "ARCHIVAL".equals(type) && version != null;
	}

	private CellStyle borderedStyle(Workbook workbook) {
		CellStyle style = workbook.createCellStyle();
		style.setBorderTop(BorderStyle.THIN);
		style.setBorderBottom(BorderStyle.THIN);
		style.setBorderLeft(BorderStyle.THIN);
		style.setBorderRight(BorderStyle.THIN);
		return style;
	}

	private LocalDate parseReportDate(String value) {
		if (value != null) {
			for (String pattern : new String[] { "dd-MM-yyyy", "dd-MMM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy" }) {
				try {
					DateTimeFormatter formatter = new DateTimeFormatterBuilder().parseCaseInsensitive()
							.appendPattern(pattern).toFormatter(Locale.ENGLISH);
					return LocalDate.parse(value.trim(), formatter);
				} catch (DateTimeParseException e) {
					// try next pattern
				}
			}
		}
		throw new IllegalArgumentException("Invalid report date: " + value);
	}

	private java.sql.Date toDate(String value) {
		return java.sql.Date.valueOf(parseReportDate(value));
	}
}