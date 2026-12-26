package com.bornfire.brf.services;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;

@Service
public class SourceResourceService {

	private static final Logger logger = LoggerFactory.getLogger(SourceResourceService.class);

	private static final int FETCH_SIZE = 1000;
	private static final int ROWS_IN_MEMORY = 100;
	private static final int TOP_BLOCK_ROWS = 6;
	private static final DateTimeFormatter SCREEN_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
	private static final DateTimeFormatter DOWNLOAD_TIME = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");

	@Autowired
	JdbcTemplate jdbcTemplate;

	@Autowired
	AuditService auditService;

	// Report key -> { name shown on screen, table name }; table names never come from the browser
	private static final Map<String, String[]> REPORTS = new LinkedHashMap<String, String[]>();

	static {
		REPORTS.put("CORE", new String[] { "CORE", "GENERAL_MASTER_TABLE" });
		REPORTS.put("TREASURY_INVEST", new String[] { "Treasury Invest", "BRF_TREASURY_INVEST_TB" });
		REPORTS.put("TREASURY_MASTER", new String[] { "Treasury Master", "BRF_TREASURY_MASTER_TB" });
		REPORTS.put("TREASURY_PLACEMENT", new String[] { "Treasury Placement", "BRF_TREASURY_PLACEMENT_ID" });
	}

	// Key -> name for the Report Selection dropdown
	public Map<String, String> getReportList() {
		Map<String, String> list = new LinkedHashMap<String, String>();
		for (Map.Entry<String, String[]> report : REPORTS.entrySet()) {
			list.put(report.getKey(), report.getValue()[0]);
		}
		return list;
	}

	public boolean isValidReport(String key) {
		return key != null && REPORTS.containsKey(key);
	}

	public String getLabel(String key) {
		return REPORTS.get(key)[0];
	}

	public String getTableName(String key) {
		return REPORTS.get(key)[1];
	}

	// Dates (yyyy-MM-dd) that have data in the table of this report
	public List<String> getAvailableDates(String key) {
		String sql = "select to_char(trunc(report_date), 'YYYY-MM-DD') from " + getTableName(key)
				+ " where report_date is not null group by trunc(report_date) order by trunc(report_date)";
		return jdbcTemplate.queryForList(sql, String.class);
	}

	public boolean hasData(String key, LocalDate date) {
		String sql = "select count(*) from " + getTableName(key)
				+ " where report_date >= ? and report_date < ? and rownum = 1";
		Integer count = jdbcTemplate.queryForObject(sql, Integer.class, java.sql.Date.valueOf(date),
				java.sql.Date.valueOf(date.plusDays(1)));
		return count != null && count > 0;
	}

	public String getFileName(String key, LocalDate date) {
		return getLabel(key).replace(" ", "_") + "_" + date.format(SCREEN_DATE) + ".xlsx";
	}

	// Writes the Excel to out and records the download (or the failure) in audit
	public void download(String key, LocalDate date, String userId, String userName, OutputStream out)
			throws IOException {
		String fileName = getFileName(key, date);
		ErrorKeepingStream stream = new ErrorKeepingStream(out);
		try {
			int rows = writeExcel(key, date, userId, userName, stream);
			audit("DOWNLOAD", key, date, fileName, "Rows: " + rows);
		} catch (IOException | RuntimeException e) {
			// The real stream error (for example the browser closing the connection) is the useful reason
			Exception reason = e;
			if (stream.firstError != null) {
				reason = stream.firstError;
			}
			logger.error("Source Resource download failed for " + key + " " + date, reason);
			audit("DOWNLOAD_FAILED", key, date, fileName, "Error: " + reason.getMessage());
			if (stream.firstError != null) {
				throw stream.firstError;
			}
			throw e;
		}
	}

	// The zip writer can hide the first write error behind a later one, so the first one is kept here
	private static class ErrorKeepingStream extends FilterOutputStream {
		IOException firstError;

		ErrorKeepingStream(OutputStream out) {
			super(out);
		}

		@Override
		public void write(int b) throws IOException {
			try {
				out.write(b);
			} catch (IOException e) {
				remember(e);
				throw e;
			}
		}

		@Override
		public void write(byte[] b, int off, int len) throws IOException {
			try {
				out.write(b, off, len);
			} catch (IOException e) {
				remember(e);
				throw e;
			}
		}

		@Override
		public void flush() throws IOException {
			try {
				out.flush();
			} catch (IOException e) {
				remember(e);
				throw e;
			}
		}

		private void remember(IOException e) {
			if (firstError == null) {
				firstError = e;
			}
		}
	}

	private void audit(String funcCode, String key, LocalDate date, String fileName, String result) {
		Map<String, String> details = new LinkedHashMap<String, String>();
		details.put("Report", getLabel(key));
		details.put("Report Date", date.format(SCREEN_DATE));
		details.put("File Name", fileName);
		details.put("Result", result);
		auditService.createBusinessAudit(getLabel(key), funcCode, "SOURCE_RESOURCE", details, getTableName(key));
	}

	// Streams the table rows into an SXSSF workbook (only a few rows stay in memory) and returns the row count
	private int writeExcel(String key, LocalDate date, String userId, String userName, OutputStream out)
			throws IOException {
		final String sql = "select * from " + getTableName(key) + " where report_date >= ? and report_date < ?";
		final java.sql.Date fromDate = java.sql.Date.valueOf(date);
		final java.sql.Date toDate = java.sql.Date.valueOf(date.plusDays(1));

		SXSSFWorkbook workbook = new SXSSFWorkbook(ROWS_IN_MEMORY);
		try {
			workbook.setCompressTempFiles(true);
			final Sheet sheet = workbook.createSheet(getLabel(key));
			final CellStyle headerStyle = createHeaderStyle(workbook);
			final CellStyle dateStyle = workbook.createCellStyle();
			dateStyle.setDataFormat(workbook.createDataFormat().getFormat("dd-MM-yyyy"));

			writeTopBlock(workbook, sheet, key, date, userId, userName);

			PreparedStatementCreator creator = new PreparedStatementCreator() {
				public PreparedStatement createPreparedStatement(Connection con) throws SQLException {
					PreparedStatement ps = con.prepareStatement(sql);
					ps.setFetchSize(FETCH_SIZE);
					ps.setDate(1, fromDate);
					ps.setDate(2, toDate);
					return ps;
				}
			};
			ResultSetExtractor<Integer> extractor = new ResultSetExtractor<Integer>() {
				public Integer extractData(ResultSet rs) throws SQLException {
					return writeRows(rs, sheet, headerStyle, dateStyle);
				}
			};
			Integer rows = jdbcTemplate.query(creator, extractor);

			// The DB connection is already released here; only the file is being sent
			workbook.write(out);
			out.flush();
			return rows;
		} finally {
			// Deletes the temp files of the streamed rows
			workbook.dispose();
		}
	}

	private CellStyle createHeaderStyle(SXSSFWorkbook workbook) {
		Font font = workbook.createFont();
		font.setBold(true);
		font.setColor(IndexedColors.WHITE.getIndex());
		CellStyle style = workbook.createCellStyle();
		style.setFont(font);
		style.setFillForegroundColor(IndexedColors.TEAL.getIndex());
		style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
		return style;
	}

	// Report, Report Date, Downloaded By, Download Time, then a blank row
	private void writeTopBlock(SXSSFWorkbook workbook, Sheet sheet, String key, LocalDate date, String userId,
			String userName) {
		Font bold = workbook.createFont();
		bold.setBold(true);
		CellStyle labelStyle = workbook.createCellStyle();
		labelStyle.setFont(bold);

		String downloadedBy = userId;
		if (userName != null && !userName.isEmpty()) {
			downloadedBy = userId + " - " + userName;
		}

		String[][] block = { { "Report", getLabel(key) }, { "Report Date", date.format(SCREEN_DATE) },
				{ "Downloaded By", downloadedBy }, { "Download Time", LocalDateTime.now().format(DOWNLOAD_TIME) } };

		for (int i = 0; i < block.length; i++) {
			Row row = sheet.createRow(i);
			Cell label = row.createCell(0);
			label.setCellValue(block[i][0]);
			label.setCellStyle(labelStyle);
			row.createCell(1).setCellValue(block[i][1]);
		}
	}

	// Header row from the result metadata, then one Excel row per DB row
	private int writeRows(ResultSet rs, Sheet sheet, CellStyle headerStyle, CellStyle dateStyle) throws SQLException {
		ResultSetMetaData meta = rs.getMetaData();
		int columnCount = meta.getColumnCount();
		int[] types = new int[columnCount + 1];

		Row headerRow = sheet.createRow(TOP_BLOCK_ROWS - 1);
		for (int c = 1; c <= columnCount; c++) {
			types[c] = meta.getColumnType(c);
			Cell cell = headerRow.createCell(c - 1);
			cell.setCellValue(meta.getColumnLabel(c));
			cell.setCellStyle(headerStyle);
			sheet.setColumnWidth(c - 1, 20 * 256);
		}
		sheet.createFreezePane(0, TOP_BLOCK_ROWS);

		int count = 0;
		while (rs.next()) {
			Row row = sheet.createRow(TOP_BLOCK_ROWS + count);
			for (int c = 1; c <= columnCount; c++) {
				writeCell(rs, row, c, types[c], dateStyle);
			}
			count++;
		}
		return count;
	}

	private void writeCell(ResultSet rs, Row row, int c, int type, CellStyle dateStyle) throws SQLException {
		if (type == Types.DATE || type == Types.TIMESTAMP || type == -101 || type == -102) {
			Timestamp value = rs.getTimestamp(c);
			if (value != null) {
				Cell cell = row.createCell(c - 1);
				cell.setCellValue(value);
				cell.setCellStyle(dateStyle);
			}
		} else if (type == Types.NUMERIC || type == Types.DECIMAL || type == Types.INTEGER || type == Types.BIGINT
				|| type == Types.SMALLINT || type == Types.TINYINT || type == Types.DOUBLE || type == Types.FLOAT
				|| type == Types.REAL) {
			BigDecimal value = rs.getBigDecimal(c);
			if (value != null) {
				row.createCell(c - 1).setCellValue(value.doubleValue());
			}
		} else {
			String value = rs.getString(c);
			if (value != null) {
				// Excel allows 32767 characters in one cell
				if (value.length() > 32767) {
					value = value.substring(0, 32767);
				}
				row.createCell(c - 1).setCellValue(value);
			}
		}
	}
}
