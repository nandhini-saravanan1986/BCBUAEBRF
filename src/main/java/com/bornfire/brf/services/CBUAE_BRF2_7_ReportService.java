package com.bornfire.brf.services;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.lang.reflect.Method;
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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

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
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.servlet.ModelAndView;

import com.bornfire.brf.entities.CBUAE_BRF2_7_Archival_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_7_Archival_Summary_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_7_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_7_Detail_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_7_Summary_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_7_Summary_Repo;
import com.bornfire.brf.entities.CBUAE_BRF2_7__Archival_Detail_Entity;
import com.bornfire.brf.entities.CBUAE_BRF2_7__Archival_Detail_Repo;

@Component
@Service
public class CBUAE_BRF2_7_ReportService {

    private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF2_7_ReportService.class);

    /* ---------- Excel row/column mapping (summary) ---------- */

    private static final int[] EXCEL_ROW_IDX = {
            11, 12, 13, 15, 16, 18, 19, 20, 21, 22,
            23, 24, 25, 26, 27, 28, 30, 31, 32, 33
    };

    private static final String[] EXCEL_ROW_PREFIX = {
            "R0030", "R0040", "R0050", "R0070", "R0080", "R0100",
            "R0110", "R0120", "R0130", "R0140", "R0150", "R0160",
            "R0170", "R0180", "R0190", "R0200", "R0220", "R0230",
            "R0240", "R0250"
    };

    private static final String[] EXCEL_COL_SUFFIX = {
            "overdue", "overdraft", "0_to_7_days", "8_to_14_days",
            "15_days_to_1_month", "1_to_2_months", "2_to_3_months",
            "3_to_6_months", "6_to_12_months", "1_to_3_years",
            "3_to_5_years", "greater_than_5_years", "total"
    };

    private static final int EXCEL_FIRST_COL = 4; // column E = Overdue

    private static final int[] EXCEL_COL_IDX = {
            4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15
    };

    private static final String[] DATE_PATTERNS = {
            "dd-MMM-yyyy", "yyyy-MM-dd", "dd-MM-yyyy",
            "dd/MM/yyyy", "yyyy/MM/dd", "dd-MMM-yy", "yyyy-MM-dd HH:mm:ss"
    };

    // FIX: pin the locale so "01-Jan-2025" parses regardless of the JVM default locale
    private static final Locale DATE_LOCALE = Locale.ENGLISH;

    @Autowired
    private Environment env;

    @Autowired
    private SessionFactory sessionFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CBUAE_BRF2_7_Detail_Repo BRF2_7_Detail_Repo;

    @Autowired
    private CBUAE_BRF2_7_Summary_Repo BRF2_7_Summary_Repo;

    @Autowired
    private CBUAE_BRF2_7_Archival_Summary_Repo BRF2_7_Archival_Summary_Repo;

    @Autowired
    private CBUAE_BRF2_7__Archival_Detail_Repo BRF2_7_archival_detail_repo;

    // FIX: Locale.ENGLISH on the shared formatter as well
    private SimpleDateFormat dateformat = new SimpleDateFormat("dd-MMM-yyyy", DATE_LOCALE);

    /* =====================================================================
     *  UTILITIES
     * ===================================================================== */

    private Date parseDate(String dateStr) {
        if (dateStr == null || dateStr.trim().isEmpty()) {
            return null;
        }
        String value = dateStr.trim();
        for (String pattern : DATE_PATTERNS) {
            try {
                // FIX: Locale.ENGLISH is required for the MMM month-name patterns
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, DATE_LOCALE);
                sdf.setLenient(false);
                return sdf.parse(value);
            } catch (ParseException ignored) {
            }
        }
        logger.warn("Unable to parse date string with any known pattern: {}", dateStr);
        return null;
    }

    private String formatDateForProcedure(Date date) {
        // FIX: Locale.ENGLISH
        return new SimpleDateFormat("dd-MM-yyyy", DATE_LOCALE).format(date);
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private <T> T getVal(Map<String, Object> record, String columnName, Class<T> type) {
        Object value = record.get(columnName);
        return value == null ? null : type.cast(value);
    }

    private Object getColumnIgnoreCase(Map<String, Object> record, String columnName) {
        if (record == null || columnName == null) return null;
        if (record.containsKey(columnName)) return record.get(columnName);
        for (Map.Entry<String, Object> entry : record.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(columnName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /* =====================================================================
     *  SUMMARY VIEW
     * ===================================================================== */

    public ModelAndView getBRF2_7View(String reportId, String fromdate, String todate, String currency,
            String dtltype, Pageable pageable, String type, String version) {

        ModelAndView mv = new ModelAndView();
        Session hs = sessionFactory.getCurrentSession();
        int pageSize = pageable.getPageSize();
        int currentPage = pageable.getPageNumber();
        int startItem = currentPage * pageSize;

        boolean isArchival = "ARCHIVAL".equalsIgnoreCase(type) && !isBlank(version);

        if (isArchival) {
            List<CBUAE_BRF2_7_Archival_Summary_Entity> t1Master = new ArrayList<>();
            Date d1 = parseDate(todate);
            if (d1 != null) {
                try {
                    t1Master = BRF2_7_Archival_Summary_Repo.getdatabydateListarchival(d1, version);
                    logger.info("BRF2.7 ARCHIVAL summary list count: {}", t1Master.size());
                } catch (Exception e) {
                    logger.error("Error fetching BRF2.7 ARCHIVAL summary for date {}", todate, e);
                }
            }
            mv.addObject("reportsummary", t1Master);
            mv.addObject("reportmaster", t1Master);
        } else {
            List<CBUAE_BRF2_7_Summary_Entity> t1Master = new ArrayList<>();
            Date d1 = parseDate(todate);
            if (d1 != null) {
                try {
                    t1Master = BRF2_7_Summary_Repo.getdatabydateList(d1);

                    // Auto-generate summary if empty
                    if (t1Master == null || t1Master.isEmpty()) {
                        logger.info("BRF2.7 summary empty for {} - calling CBUAE_BRF2_7_SUMMARY_PROCEDURE", todate);
                        try {
                            String formattedDate = formatDateForProcedure(d1);
                            jdbcTemplate.update("BEGIN CBUAE_BRF2_7_SUMMARY_PROCEDURE(?); END;", formattedDate);
                            t1Master = BRF2_7_Summary_Repo.getdatabydateList(d1);
                            logger.info("BRF2.7 summary count after procedure: {}",
                                    t1Master != null ? t1Master.size() : 0);
                        } catch (Exception procEx) {
                            logger.warn("Could not execute CBUAE_BRF2_7_SUMMARY_PROCEDURE: {}", procEx.getMessage());
                        }
                    }
                } catch (Exception e) {
                    logger.error("Error fetching BRF2.7 summary for date {}", todate, e);
                }
            }
            mv.addObject("reportsummary", t1Master);
            mv.addObject("reportmaster", t1Master);
        }

        mv.setViewName("BRF/BRF2_7");
        mv.addObject("displaymode", "summary");
        mv.addObject("reportsflag", "reportsflag");
        mv.addObject("menu", reportId);
        mv.addObject("reportId", reportId);
        mv.addObject("fromdate", toPageDate(fromdate));
        mv.addObject("todate", toPageDate(todate));
        mv.addObject("currency", currency);
        mv.addObject("type", type);
        mv.addObject("version", version);

        return mv;
    }

    /* =====================================================================
     *  ARCHIVAL LIST
     * ===================================================================== */

    public List<Object> getBRF2_7Archival() {
        List<Object> list = new ArrayList<>();
        try {
            list = BRF2_7_Archival_Summary_Repo.getBRF2_7archival();
            logger.info("BRF2.7 archival count: {}", list.size());
        } catch (Exception e) {
            logger.error("Error fetching BRF2.7 archival data", e);
        }
        return list;
    }

    /* =====================================================================
     *  DETAILS VIEW
     * ===================================================================== */

    public ModelAndView getBRF2_7currentDtl(String reportId, String fromdate, String todate, String currency,
            String dtltype, Pageable pageable, String filter, String type, String version) {

        int pageSize = pageable.getPageSize();
        int currentPage = pageable.getPageNumber();
        int totalPages = 0;

        ModelAndView mv = new ModelAndView();
        boolean isArchival = "ARCHIVAL".equalsIgnoreCase(type) && !isBlank(version);

        String rowId = null;
        String columnId = null;
        if (filter != null && filter.contains(",")) {
            String[] parts = filter.split(",");
            if (parts.length >= 2) {
                rowId = parts[0];
                columnId = parts[1];
            }
        }

        Date d1 = parseDate(todate);

        if (isArchival) {
            List<CBUAE_BRF2_7__Archival_Detail_Entity> t1Dt1 = new ArrayList<>();
            if (d1 != null) {
                try {
                    if (rowId != null && columnId != null) {
                        t1Dt1 = BRF2_7_archival_detail_repo.GetDataByRowIdAndColumnId(rowId, columnId, d1, version);
                    } else {
                        t1Dt1 = BRF2_7_archival_detail_repo.getdatabydateList(d1, version);
                    }
                    // FIX: strip null elements — a null element in reportdetails caused the
                    //      Thymeleaf "Property or field 'custId' cannot be found on null" error
                    t1Dt1 = t1Dt1.stream().filter(Objects::nonNull).collect(Collectors.toList());
                    logger.info("BRF2.7 archival detail count: {}", t1Dt1.size());
                } catch (Exception e) {
                    logger.error("Error fetching BRF2.7 ARCHIVAL detail for date {}", todate, e);
                }
            }
            mv.addObject("reportdetails", t1Dt1);
            mv.addObject("reportmaster12", t1Dt1);
        } else {
            List<CBUAE_BRF2_7_Detail_Entity> t1Dt1 = new ArrayList<>();
            if (d1 != null) {
                try {
                    if (rowId != null && columnId != null) {
                        t1Dt1 = BRF2_7_Detail_Repo.GetDataByRowIdAndColumnId(rowId, columnId, d1);
                    } else {
                        t1Dt1 = BRF2_7_Detail_Repo.getdatabydateList(d1, currentPage, pageSize);
                        totalPages = BRF2_7_Detail_Repo.getdatacount(d1);
                        mv.addObject("pagination", "YES");
                    }
                    // FIX: strip null elements (same issue as archival branch above)
                    t1Dt1 = t1Dt1.stream().filter(Objects::nonNull).collect(Collectors.toList());
                    logger.info("BRF2.7 detail count: {}", t1Dt1.size());
                } catch (Exception e) {
                    logger.error("Error fetching BRF2.7 detail for date {}", todate, e);
                }
            }
            mv.addObject("reportdetails", t1Dt1);
            mv.addObject("reportmaster12", t1Dt1);
        }

        mv.setViewName("BRF/BRF2_7");
        mv.addObject("currentPage", currentPage);
        mv.addObject("totalPages", (int) Math.ceil((double) totalPages / 100));
        mv.addObject("displaymode", "Details");
        mv.addObject("reportsflag", "reportsflag");
        mv.addObject("menu", reportId);
        mv.addObject("reportId", reportId);
        mv.addObject("fromdate", toPageDate(fromdate));
        mv.addObject("todate", toPageDate(todate));
        mv.addObject("currency", currency);
        mv.addObject("type", type);
        mv.addObject("version", version);

        return mv;
    }

    /* =====================================================================
     *  EDIT / UPDATE
     * ===================================================================== */

    public ModelAndView getViewOrEditPage(String custId, String acctNo, String formMode) {

        ModelAndView mv = new ModelAndView("BRF/BRF2_7");

        try {
            Map<String, Object> existing = null;

            String sql = "SELECT * FROM CBUAE_BRF2_7_DETAILTABLE WHERE 1=1 ";
            List<Object> params = new ArrayList<>();

            if (!isBlank(acctNo)) {
                sql += "AND TRIM(ACCT_NUMBER) = ? ";
                params.add(acctNo.trim());
            }

            if (!isBlank(custId)) {
                sql += "AND TRIM(CUST_ID) = ? ";
                params.add(custId.trim());
            }

            sql += "ORDER BY REPORT_DATE DESC";

            if (!params.isEmpty()) {
                List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, params.toArray());
                if (!rows.isEmpty()) {
                    existing = rows.get(0);
                }
            }

            if (existing != null) {
                existing.put("custId", existing.get("CUST_ID"));
                existing.put("acctNumber", existing.get("ACCT_NUMBER"));
                existing.put("acctName", existing.get("ACCT_NAME"));
                existing.put("acctBalanceInAed", existing.get("ACCT_BALANCE_IN_AED"));
                existing.put("rowId", existing.get("ROW_ID"));
                existing.put("columnId", existing.get("COLUMN_ID"));

                /*
                 * IMPORTANT:
                 * Template line 1386 uses:
                 *   #dates.format(BRF2_7['reportDate'], 'yyyy-MM-dd')
                 * #dates.format requires a java.util.Date object, NOT a String.
                 */
                Object reportDateObj = existing.get("REPORT_DATE");
                Date reportDate = null;

                if (reportDateObj instanceof Date) {
                    reportDate = (Date) reportDateObj;
                } else if (reportDateObj != null) {
                    reportDate = parseDate(reportDateObj.toString());
                }

                if (reportDate != null) {
                    existing.put("reportDate", reportDate); // Date object for #dates.format
                    existing.put("reportDateStr", new SimpleDateFormat("yyyy-MM-dd", DATE_LOCALE).format(reportDate));
                    mv.addObject("asondate", new SimpleDateFormat("dd-MM-yyyy", DATE_LOCALE).format(reportDate));
                } else {
                    existing.put("reportDate", reportDateObj);
                }

                mv.addObject("BRF2_7", existing);
                logger.info("Loaded BRF2_7 edit record: custId={}, acctNo={}, reportDate={}",
                        custId, acctNo, reportDate);
            } else {
                logger.warn("No BRF2_7 record found for edit: custId={}, acctNo={}", custId, acctNo);
            }
        } catch (Exception e) {
            logger.error("Error loading BRF2_7 record for edit", e);
        }

        mv.addObject("reportid", "BRF2_7");
        mv.addObject("displaymode", "edit");
        mv.addObject("formmode", formMode != null ? formMode : "edit");

        return mv;
    }

    @Transactional
    public ResponseEntity<?> updateDetailEdit(HttpServletRequest request) {

        try {
            String custId = request.getParameter("custId");
            String acctNo = request.getParameter("acctNumber");
            if (isBlank(acctNo)) {
                acctNo = request.getParameter("acctNo");
            }
            String rowId = request.getParameter("rowId");
            String columnId = request.getParameter("columnId");
            String balanceStr = request.getParameter("acctBalanceInAed");
            String reportDateStr = request.getParameter("reportDate");
            if (isBlank(reportDateStr)) {
                reportDateStr = request.getParameter("asondate");
            }
            if (isBlank(reportDateStr)) {
                reportDateStr = request.getParameter("todate");
            }

            logger.info("Received BRF2_7 update: custId={}, acctNo={}, rowId={}, columnId={}, reportDate={}",
                    custId, acctNo, rowId, columnId, reportDateStr);

            Date date = parseDate(reportDateStr);
            if (date == null) {
                return ResponseEntity.badRequest().body("Invalid report date.");
            }
            java.sql.Date sqlReportDate = new java.sql.Date(date.getTime());

            String sql = "SELECT * FROM CBUAE_BRF2_7_DETAILTABLE "
                    + "WHERE TRUNC(REPORT_DATE) = ? AND TRIM(CUST_ID) = ? AND TRIM(ACCT_NUMBER) = ? "
                    + "AND TRIM(ROW_ID) = ? AND TRIM(COLUMN_ID) = ?";

            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    sql, sqlReportDate, custId, acctNo, rowId, columnId);
            Map<String, Object> existing = rows.isEmpty() ? null : rows.get(0);

            if (existing == null) {
                logger.warn("No BRF2_7 record found for customer {} and account {}", custId, acctNo);
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Record not found for update.");
            }

            boolean isChanged = false;
            BigDecimal updateBalance = null;

            if (balanceStr != null && !balanceStr.trim().isEmpty()) {
                BigDecimal newBalance = new BigDecimal(balanceStr.trim()).setScale(3, RoundingMode.HALF_UP);
                BigDecimal oldBalance = existing.get("ACCT_BALANCE_IN_AED") != null
                        ? new BigDecimal(existing.get("ACCT_BALANCE_IN_AED").toString())
                        : null;

                if (oldBalance == null || oldBalance.compareTo(newBalance) != 0) {
                    updateBalance = newBalance;
                    isChanged = true;
                    logger.info("BRF2_7 account balance updated to {}", newBalance);
                }
            }

            if (isChanged) {
                sql = "UPDATE CBUAE_BRF2_7_DETAILTABLE SET ACCT_BALANCE_IN_AED = ? "
                        + "WHERE TRUNC(REPORT_DATE) = ? AND TRIM(CUST_ID) = ? AND TRIM(ACCT_NUMBER) = ? "
                        + "AND TRIM(ROW_ID) = ? AND TRIM(COLUMN_ID) = ?";

                int rowsAffected = jdbcTemplate.update(sql, updateBalance, sqlReportDate,
                        custId, acctNo, rowId, columnId);
                logger.info("BRF2_7 detail table rows updated: {}", rowsAffected);

                if (rowsAffected == 0) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Record not found for update.");
                }

                sql = "UPDATE CBUAE_BRF2_7_SUMMARYTABLE SET ENTITY_FLG = 'N' WHERE TRUNC(REPORT_DATE) = ?";
                int summaryRowsAffected = jdbcTemplate.update(sql, sqlReportDate);
                logger.info("BRF2_7 summary table rows updated: {}", summaryRowsAffected);

                String formattedDate = formatDateForProcedure(date);
                logger.info("Calling CBUAE_BRF2_7_SUMMARY_PROCEDURE({})", formattedDate);
                jdbcTemplate.update("BEGIN CBUAE_BRF2_7_SUMMARY_PROCEDURE(?); END;", formattedDate);
                logger.info("CBUAE_BRF2_7_SUMMARY_PROCEDURE finished");

                return ResponseEntity.ok("Record updated successfully!");
            } else {
                logger.info("No changes detected for BRF2_7 account: {}", acctNo);
                return ResponseEntity.ok("No changes were made.");
            }
        } catch (Exception e) {
            logger.error("Error updating BRF2_7 record", e);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error updating record: " + e.getMessage());
        }
    }

    /* =====================================================================
     *  SUMMARY EXCEL EXPORT (current + archival)
     * ===================================================================== */

    public byte[] getBRF2_7Excel(String filename, String reportId, String fromdate, String todate,
            String currency, String dtltype, String type, String version) throws Exception {

        logger.info("Service: Starting BRF2.7 Summary Excel generation.");

        boolean isArchival = "ARCHIVAL".equalsIgnoreCase(type) && !isBlank(version);
        if (isArchival) {
            return getBRF2_7ExcelARCHIVAL(filename, reportId, fromdate, todate, currency, dtltype, type, version);
        }

        Date d1 = parseDate(todate);
        List<CBUAE_BRF2_7_Summary_Entity> dataList = d1 != null
                ? BRF2_7_Summary_Repo.getdatabydateList(d1)
                : new ArrayList<>();

        if (dataList.isEmpty()) {
            logger.warn("Service: No data found for BRF2.7 summary report. Returning empty result.");
            return new byte[0];
        }

        return generateSummaryExcelFromTemplate(filename, dataList);
    }

    public byte[] getBRF2_7ExcelARCHIVAL(String filename, String reportId, String fromdate, String todate,
            String currency, String dtltype, String type, String version) throws Exception {

        logger.info("Service: Starting BRF2.7 ARCHIVAL Summary Excel generation.");

        Date d1 = parseDate(todate);
        List<CBUAE_BRF2_7_Archival_Summary_Entity> dataList = d1 != null
                ? BRF2_7_Archival_Summary_Repo.getdatabydateListarchival(d1, version)
                : new ArrayList<>();

        if (dataList.isEmpty()) {
            logger.warn("Service: No data found for BRF2.7 ARCHIVAL summary report. Returning empty result.");
            return new byte[0];
        }

        return generateSummaryExcelFromTemplate(filename, dataList);
    }

    /* =====================================================================
     *  DETAIL EXCEL EXPORT  (restored - refers to 2.4 structure)
     * ===================================================================== */

    public byte[] getBRF2_7DetailExcel(
            String filename,
            String fromdate,
            String todate,
            String currency,
            String dtltype,
            String type,
            String version) {

        logger.info("Service: Starting BRF2.7 Detail Excel generation.");

        Date parsed = parseDate(todate);
        Object dateParam = parsed != null ? new java.sql.Date(parsed.getTime()) : todate;

        boolean isArchival = "ARCHIVAL".equalsIgnoreCase(type) && !isBlank(version);

        List<Map<String, Object>> detailList = new ArrayList<>();

        try {
            if (isArchival) {
                try {
                    String sql = "SELECT * FROM CBUAE_BRF2_7_DETAILTABLE "
                            + "WHERE TRUNC(REPORT_DATE) = ? AND REPORT_VERSION = ? "
                            + "ORDER BY ACCT_NUMBER";
                    detailList = jdbcTemplate.queryForList(sql, dateParam, version);
                } catch (Exception ex1) {
                    logger.warn("CBUAE_BRF2_7_DETAILTABLE with REPORT_VERSION failed, trying archival table: {}",
                            ex1.getMessage());
                    String sql = "SELECT * FROM CBUAE_BRF2_7_ARCHIVAL_DETAILTABLE "
                            + "WHERE TRUNC(REPORT_DATE) = ? AND REPORT_VERSION = ? "
                            + "ORDER BY ACCT_NUMBER";
                    detailList = jdbcTemplate.queryForList(sql, dateParam, version);
                }
            } else {
                String sql = "SELECT * FROM CBUAE_BRF2_7_DETAILTABLE "
                        + "WHERE TRUNC(REPORT_DATE) = ? ORDER BY ACCT_NUMBER";
                detailList = jdbcTemplate.queryForList(sql, dateParam);
            }

            logger.info("BRF2.7 detail rows for excel: {}", detailList.size());

        } catch (Exception e) {
            logger.error("Error fetching BRF2.7 detail rows for excel", e);
        }

        if (detailList.isEmpty()) {
            logger.warn("Service: No data found for BRF2.7 detail report. Returning empty result.");
            return new byte[0];
        }

        return buildDetailWorkbook(detailList);
    }

    private byte[] buildDetailWorkbook(List<Map<String, Object>> detailList) {

        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            XSSFSheet sheet = workbook.createSheet("BRF2.7 Details");

            CreationHelper createHelper = workbook.getCreationHelper();

            // Header style
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setFontHeightInPoints((short) 10);
            headerFont.setFontName("Arial");

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            // Text style
            Font dataFont = workbook.createFont();
            dataFont.setFontHeightInPoints((short) 9);
            dataFont.setFontName("Arial");

            CellStyle textStyle = workbook.createCellStyle();
            textStyle.setFont(dataFont);
            textStyle.setBorderBottom(BorderStyle.THIN);
            textStyle.setBorderTop(BorderStyle.THIN);
            textStyle.setBorderLeft(BorderStyle.THIN);
            textStyle.setBorderRight(BorderStyle.THIN);

            // Number style
            CellStyle numberStyle = workbook.createCellStyle();
            numberStyle.setFont(dataFont);
            numberStyle.setDataFormat(createHelper.createDataFormat().getFormat("#,##0.000"));
            numberStyle.setAlignment(HorizontalAlignment.RIGHT);
            numberStyle.setBorderBottom(BorderStyle.THIN);
            numberStyle.setBorderTop(BorderStyle.THIN);
            numberStyle.setBorderLeft(BorderStyle.THIN);
            numberStyle.setBorderRight(BorderStyle.THIN);

            // Date style
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setFont(dataFont);
            dateStyle.setDataFormat(createHelper.createDataFormat().getFormat("dd-MM-yyyy"));
            dateStyle.setAlignment(HorizontalAlignment.CENTER);
            dateStyle.setBorderBottom(BorderStyle.THIN);
            dateStyle.setBorderTop(BorderStyle.THIN);
            dateStyle.setBorderLeft(BorderStyle.THIN);
            dateStyle.setBorderRight(BorderStyle.THIN);

            // Header row
            String[] headers = {
                    "Customer ID", "Account Number", "Account Name",
                    "Account Balance (AED)", "Row ID", "Column ID", "Report Date"
            };

            XSSFRow headerRow = sheet.createRow(0);
            for (int c = 0; c < headers.length; c++) {
                Cell cell = headerRow.createCell(c);
                cell.setCellValue(headers[c]);
                cell.setCellStyle(headerStyle);
            }

            // Data rows
            for (int i = 0; i < detailList.size(); i++) {
                Map<String, Object> record = detailList.get(i);
                XSSFRow row = sheet.createRow(i + 1);

                // Cust ID
                Cell c0 = row.createCell(0);
                Object custId = getColumnIgnoreCase(record, "CUST_ID");
                c0.setCellValue(custId != null ? custId.toString() : "");
                c0.setCellStyle(textStyle);

                // Account Number
                Cell c1 = row.createCell(1);
                Object acctNo = getColumnIgnoreCase(record, "ACCT_NUMBER");
                c1.setCellValue(acctNo != null ? acctNo.toString() : "");
                c1.setCellStyle(textStyle);

                // Account Name
                Cell c2 = row.createCell(2);
                Object acctName = getColumnIgnoreCase(record, "ACCT_NAME");
                c2.setCellValue(acctName != null ? acctName.toString() : "");
                c2.setCellStyle(textStyle);

                // Balance
                Cell c3 = row.createCell(3);
                Object balObj = getColumnIgnoreCase(record, "ACCT_BALANCE_IN_AED");
                if (balObj instanceof Number) {
                    c3.setCellValue(((Number) balObj).doubleValue());
                    c3.setCellStyle(numberStyle);
                } else if (balObj != null && !balObj.toString().trim().isEmpty()) {
                    try {
                        c3.setCellValue(new BigDecimal(balObj.toString()).doubleValue());
                        c3.setCellStyle(numberStyle);
                    } catch (Exception ex) {
                        c3.setCellValue(balObj.toString());
                        c3.setCellStyle(textStyle);
                    }
                } else {
                    c3.setCellStyle(textStyle);
                }

                // Row ID
                Cell c4 = row.createCell(4);
                Object rowId = getColumnIgnoreCase(record, "ROW_ID");
                c4.setCellValue(rowId != null ? rowId.toString() : "");
                c4.setCellStyle(textStyle);

                // Column ID
                Cell c5 = row.createCell(5);
                Object columnId = getColumnIgnoreCase(record, "COLUMN_ID");
                c5.setCellValue(columnId != null ? columnId.toString() : "");
                c5.setCellStyle(textStyle);

                // Report Date
                Cell c6 = row.createCell(6);
                Object reportDateObj = getColumnIgnoreCase(record, "REPORT_DATE");
                Date reportDate = null;
                if (reportDateObj instanceof Date) {
                    reportDate = (Date) reportDateObj;
                } else if (reportDateObj != null) {
                    reportDate = parseDate(reportDateObj.toString());
                }
                if (reportDate != null) {
                    c6.setCellValue(reportDate);
                    c6.setCellStyle(dateStyle);
                } else if (reportDateObj != null) {
                    c6.setCellValue(reportDateObj.toString());
                    c6.setCellStyle(textStyle);
                } else {
                    c6.setCellStyle(textStyle);
                }
            }

            // Auto-size columns (reasonably)
            for (int c = 0; c < headers.length; c++) {
                sheet.autoSizeColumn(c);
                int width = sheet.getColumnWidth(c);
                sheet.setColumnWidth(c, Math.min(width + 512, 10000));
            }

            workbook.write(out);
            logger.info("Service: BRF2.7 Detail Excel generated successfully.");
            return out.toByteArray();
        } catch (Exception e) {
            logger.error("Error generating BRF2.7 Detail Excel", e);
            return new byte[0];
        }
    }

    /* =====================================================================
     *  SHARED SUMMARY EXCEL WRITER (template based)
     * ===================================================================== */

    private byte[] generateSummaryExcelFromTemplate(String filename, List<?> dataList) throws Exception {

        String templateDir = env.getProperty("output.exportpathtemp");
        Path templatePath = Paths.get(templateDir, filename);

        logger.info("Service: Attempting to load summary template from path: {}", templatePath.toAbsolutePath());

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
            Object record = dataList.get(0);

            // R0020 to R0620. Excel row index (0-based) = rowNo / 10 + 8
            for (int rowNo = 20; rowNo <= 620; rowNo += 10) {
                if (rowNo == 430) {
                    continue; // "LIABILITIES" heading row
                }

                String prefix = String.format("R%04d", rowNo);
                int rowIdx = rowNo / 10 + 8;

                Row row = sheet.getRow(rowIdx);
                if (row == null) {
                    row = sheet.createRow(rowIdx);
                }

                for (int c = 0; c < EXCEL_COL_SUFFIX.length; c++) {
                    // Liabilities have no Overdue / Overdraft (grey cells)
                    if (rowNo >= 440 && c < 2) {
                        continue;
                    }
                    // Other Assets (R0410) has no Overdue / Overdraft either
                    if ((rowNo == 410 || rowNo == 420) && c < 2) {
                        continue;
                    }

                    BigDecimal value = getFieldValue(record, "get" + prefix + "_" + EXCEL_COL_SUFFIX[c]);
                    if (value == null) {
                        continue;
                    }

                    Cell cell = row.getCell(EXCEL_FIRST_COL + c);
                    if (cell == null) {
                        cell = row.createCell(EXCEL_FIRST_COL + c);
                    }

                    // keep template formulas and template styling
                    if (cell.getCellType() != Cell.CELL_TYPE_FORMULA) {
                        cell.setCellValue(value.doubleValue());
                    }
                }
            }

            // recalculate subtotal and total formulas
            workbook.setForceFormulaRecalculation(true);
            try {
                workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            } catch (Exception e) {
                logger.warn("Could not pre-calculate formulas: {}", e.getMessage());
            }

            workbook.write(out);
            logger.info("Service: BRF2.7 Summary Excel generation completed successfully.");
            return out.toByteArray();
        }
    }

    private CellStyle createNumberStyle(Workbook workbook) {
        Font font = workbook.createFont();
        font.setFontHeightInPoints((short) 8);
        font.setFontName("Arial");

        CellStyle style = workbook.createCellStyle();
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setFont(font);
        return style;
    }

    private CellStyle createTextStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    private BigDecimal getFieldValue(Object record, String getterName) {
        try {
            Method method = record.getClass().getMethod(getterName);
            Object result = method.invoke(record);
            if (result == null) {
                return null;
            }
            if (result instanceof BigDecimal) {
                return (BigDecimal) result;
            }
            if (result instanceof Number) {
                return new BigDecimal(result.toString());
            }
            return null;
        } catch (NoSuchMethodException e) {
            logger.warn("Getter not found on {}: {}", record.getClass().getSimpleName(), getterName);
            return null;
        } catch (Exception e) {
            logger.error("Error invoking {} on {}: {}", getterName, record.getClass().getSimpleName(),
                    e.getMessage());
            return null;
        }
    }
 // The page must send dates back to the controller as dd/MM/yyyy
    private String toPageDate(String dateStr) {
        Date date = parseDate(dateStr);
        return date == null ? dateStr : new SimpleDateFormat("dd/MM/yyyy", DATE_LOCALE).format(date);
    }
}