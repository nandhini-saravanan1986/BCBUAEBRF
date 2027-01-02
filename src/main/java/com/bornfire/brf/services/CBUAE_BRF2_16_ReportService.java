package com.bornfire.brf.services;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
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
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.ModelAndView;

import com.bornfire.brf.entities.*;

@Service
public class CBUAE_BRF2_16_ReportService {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF2_16_ReportService.class);

	@Autowired
	private Environment env;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private CBUAE_BRF2_16_Detail_Repo detailRepo;
	@Autowired
	private CBUAE_BRF2_16_Summary_Repo summaryRepo;
	@Autowired
	private CBUAE_BRF2_16_Archival_Detail_Repo archivalDetailRepo;
	@Autowired
	private CBUAE_BRF2_16_Archival_Summary_Repo archivalSummaryRepo;

	private static boolean isArchival(String type, String version) {
		return "ARCHIVAL".equals(type) && version != null;
	}

	private static Date parseDate(String value) {
		for (String pattern : new String[] { "dd/MM/yyyy", "dd-MMM-yyyy" }) {
			try {
				SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.ENGLISH);
				f.setLenient(false);
				return f.parse(value);
			} catch (ParseException e) {
				// try the next pattern
			}
		}
		throw new IllegalArgumentException("Invalid date: " + value);
	}

	public ModelAndView getBRF2_16View(String reportId, String fromdate, String todate, String currency, String dtltype,
			Pageable pageable, String type, String version) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_16");
		Date date = parseDate(todate);
		if (isArchival(type, version)) {
			mv.addObject("reportsummary", archivalSummaryRepo.getdatabydateListarchival(date, version));
		} else {
			mv.addObject("reportsummary", summaryRepo.getdatabydateList(date));
		}
		mv.addObject("displaymode", "summary");
		return mv;
	}

	public ModelAndView getBRF2_16currentDtl(String reportId, String fromdate, String todate, String currency,
			String dtltype, Pageable pageable, String filter, String type, String version) {
		ModelAndView mv = new ModelAndView("BRF/BRF2_16");
		int pageSize = pageable.getPageSize();
		int currentPage = pageable.getPageNumber();
		int total = 0;
		Date date = parseDate(todate);
		boolean archival = isArchival(type, version);
		String[] parts = filter != null ? filter.split(",") : new String[0];
		List<?> rows;

		if (parts.length >= 2) {
			rows = archival ? archivalDetailRepo.GetDataByRowIdAndColumnId(parts[0], parts[1], date, version)
					: detailRepo.GetDataByRowIdAndColumnId(parts[0], parts[1], date);
		} else {
			if (archival) {
				rows = archivalDetailRepo.getdatabydateList(date, version, currentPage, pageSize);
				total = archivalDetailRepo.getdatacount(date, version);
			} else {
				rows = detailRepo.getdatabydateList(date, currentPage, pageSize);
				total = detailRepo.getdatacount(date);
			}
			mv.addObject("pagination", "YES");
		}

		mv.addObject("reportdetails", rows);
		mv.addObject("reportmaster12", rows);
		mv.addObject("displaymode", "Details");
		mv.addObject("currentPage", currentPage);
		mv.addObject("totalPages", (int) Math.ceil((double) total / 100));
		mv.addObject("reportsflag", "reportsflag");
		mv.addObject("menu", reportId);
		return mv;
	}

	public List<Object> getBRF2_16Archival() {
		List<Object> list = new ArrayList<>();
		try {
			list = archivalSummaryRepo.getbrf2_16archival();
		} catch (Exception e) {
			logger.error("Error fetching BRF2_16 archival data", e);
		}
		return list;
	}

	@Transactional
	public ResponseEntity<String> updateDetailEdit(HttpServletRequest request) {
		Date date = parseDate(request.getParameter("reportDate"));
		BigDecimal balance = new BigDecimal(request.getParameter("acctBalanceInAed"));

		List<CBUAE_BRF2_16_Detail_Entity> matches = detailRepo.getdatabydateList(date).stream()
				.filter(d -> same(d.getCustId(), request.getParameter("custId"))
						&& same(d.getAcctNumber(), request.getParameter("acctNumber"))
						&& same(d.getRowId(), request.getParameter("rowId"))
						&& same(d.getColumnId(), request.getParameter("columnId")))
				.collect(Collectors.toList());

		if (matches.size() != 1) {
			return ResponseEntity.status(HttpStatus.CONFLICT)
					.body("Update not done: " + matches.size() + " records match this row.");
		}
		CBUAE_BRF2_16_Detail_Entity record = matches.get(0);
		if (record.getAcctBalanceInAed() != null && record.getAcctBalanceInAed().compareTo(balance) == 0) {
			return ResponseEntity.ok("No changes were made.");
		}
		record.setAcctBalanceInAed(balance);
		detailRepo.save(record);

		String procDate = new SimpleDateFormat("dd-MM-yyyy").format(date);
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
			@Override
			public void afterCommit() {
				try {
					jdbcTemplate.update("BEGIN CBUAE_BRF2_16_SUMMARY_PROCEDURE(?); END;", procDate);
				} catch (Exception e) {
					logger.error("Summary procedure failed for {}", procDate, e);
				}
			}
		});
		return ResponseEntity.ok("Record updated successfully!");
	}

	private static boolean same(Object stored, String sent) {
		return Objects.equals(Objects.toString(stored, ""), Objects.toString(sent, ""));
	}

	public byte[] getBRF2_16Excel(String filename, String reportId, String fromdate, String todate, String currency,
			String dtltype, String type, String version) throws Exception {
		Date date = parseDate(todate);
		List<?> data = isArchival(type, version) ? archivalSummaryRepo.getdatabydateListarchival(date, version)
				: summaryRepo.getdatabydateList(date);
		if (data.isEmpty()) {
			return new byte[0];
		}
		Path template = Paths.get(env.getProperty("output.exportpathtemp"), filename);
		if (!Files.isReadable(template)) {
			throw new FileNotFoundException("Template not found or not readable: " + template.toAbsolutePath());
		}

		try (InputStream in = Files.newInputStream(template);
				Workbook workbook = WorkbookFactory.create(in);
				ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet = workbook.getSheetAt(0);
			CellStyle textStyle = bordered(workbook);
			CellStyle numberStyle = bordered(workbook);
			Font font = workbook.createFont();
			font.setFontHeightInPoints((short) 8);
			font.setFontName("Arial");
			numberStyle.setFont(font);

			String[] fields = { "market_value", "eligible_value", "mv_unencum_sec", "ev_unencum_sec",
					"mv_unencum_centralbank", "ev_unencum_centralbank" };
			BeanWrapper record = new BeanWrapperImpl(data.get(0));

			// R0020 to R0080 go to sheet rows 11 to 17, columns E to J
			for (int r = 0; r < 7; r++) {
				Row row = sheet.getRow(10 + r);
				if (row == null) {
					row = sheet.createRow(10 + r);
				}
				for (int c = 0; c < fields.length; c++) {
					if (r == 6 && c % 2 == 1) {
						continue; // R0080 has no eligible value columns
					}
					Object value = record.getPropertyValue("r00" + (r + 2) + "0_" + fields[c]);
					Cell cell = row.createCell(4 + c);
					if (value != null) {
						cell.setCellValue(((Number) value).doubleValue());
						cell.setCellStyle(numberStyle);
					} else {
						cell.setCellValue("");
						cell.setCellStyle(textStyle);
					}
				}
			}
			workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
			workbook.write(out);
			return out.toByteArray();
		}
	}

	public byte[] getBRF2_16DetailExcel(String filename, String fromdate, String todate, String currency,
			String dtltype, String type, String version) {
		Date date = parseDate(todate);
		List<?> data = isArchival(type, version) ? archivalDetailRepo.getdatabydateList(date, version)
				: detailRepo.getdatabydateList(date);

		try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet sheet = workbook.createSheet("BRF2_16Details");

			CellStyle headerStyle = bordered(workbook);
			Font bold = workbook.createFont();
			bold.setBold(true);
			headerStyle.setFont(bold);
			headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
			CellStyle dataStyle = bordered(workbook);
			CellStyle balanceStyle = bordered(workbook);
			balanceStyle.setDataFormat(workbook.createDataFormat().getFormat("0.000"));

			String[] headers = { "CUST ID", "ACCT NO", "ACCT NAME", "ACCT BALANCE", "ROWID", "COLUMNID",
					"REPORT_DATE" };
			String[] fields = { "custId", "acctNumber", "acctName", "acctBalanceInAed", "rowId", "columnId",
					"reportDate" };

			Row header = sheet.createRow(0);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = header.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(headerStyle);
				sheet.setColumnWidth(i, 5000);
			}

			int rowIndex = 1;
			for (Object item : data) {
				BeanWrapper record = new BeanWrapperImpl(item);
				Row row = sheet.createRow(rowIndex++);
				for (int i = 0; i < fields.length; i++) {
					Object value = record.getPropertyValue(fields[i]);
					Cell cell = row.createCell(i);
					cell.setCellStyle(i == 3 ? balanceStyle : dataStyle);
					if (i == 3) {
						cell.setCellValue(value == null ? 0 : ((Number) value).doubleValue());
					} else if (value instanceof Date) {
						cell.setCellValue(new SimpleDateFormat("dd-MM-yyyy").format((Date) value));
					} else {
						cell.setCellValue(Objects.toString(value, ""));
					}
				}
			}
			workbook.write(out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException("Error generating BRF2_16 Excel", e);
		}
	}

	private static CellStyle bordered(Workbook workbook) {
		CellStyle style = workbook.createCellStyle();
		style.setBorderTop(BorderStyle.THIN);
		style.setBorderBottom(BorderStyle.THIN);
		style.setBorderLeft(BorderStyle.THIN);
		style.setBorderRight(BorderStyle.THIN);
		return style;
	}
}