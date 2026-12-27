package com.bornfire.brf.controllers;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.ObjectUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import com.bornfire.brf.services.ErrorPageAttributes;
import com.bornfire.brf.services.NoDataException;
import com.bornfire.brf.services.RegulatoryReportServices;

@Controller
@ConfigurationProperties("default")
@RequestMapping(value = "Reports")
public class CBUAE_BRF_ReportsController {

	private static final Logger logger = LoggerFactory.getLogger(CBUAE_BRF_ReportsController.class);
	@Autowired
	RegulatoryReportServices regreportServices;

	// Detail downloads that failed, with the answer to give when the page asks for the file
	private final Map<String, ResponseEntity<ByteArrayResource>> failedJobs = new ConcurrentHashMap<>();

	private String pagesize;

	public String getPagesize() {
		return pagesize;
	}

	public void setPagesize(String pagesize) {
		this.pagesize = pagesize;
	}

	DateFormat dateFormat = new SimpleDateFormat("dd-MMM-yyyy");

	// To show the required report at the first stage
	@RequestMapping(value = "{reportid}", method = { RequestMethod.GET, RequestMethod.POST })
	public ModelAndView reportView(@PathVariable("reportid") String reportid,
			@RequestParam(value = "function", required = false) String function,
			@RequestParam("asondate") String asondate, @RequestParam(required = false) String fromdate,
			@RequestParam("todate") String todate, @RequestParam(value = "currency", required = false) String currency,
			@RequestParam(value = "subreportid", required = false) String subreportid,
			@RequestParam(value = "secid", required = false) String secid,
			@RequestParam(value = "dtltype", required = false) String dtltype,
			@RequestParam(value = "type", required = false) String type,
			@RequestParam(value = "version", required = false) String version,
			@RequestParam(value = "page", required = false) Optional<Integer> page,
			@RequestParam(value = "size", required = false) Optional<Integer> size,
			@RequestParam(value = "reportingTime", required = false) String reportingTime, Model md,
			HttpServletRequest req, BigDecimal srl_no) {

		String userid = (String) req.getSession().getAttribute("USERID");
		String roleid = (String) req.getSession().getAttribute("ROLEID");
		String accesscode = (String) req.getSession().getAttribute("ACCESSCODE");

		int currentPage = page.orElse(0);
		int pageSize = size.orElse(Integer.parseInt(pagesize));
		System.out.println("date" + fromdate);
		// Assigning required Modal Attributes
		md.addAttribute("UserId", userid);
		md.addAttribute("RoleId", roleid);
		md.addAttribute("UserCol", accesscode);
		md.addAttribute("reportid", reportid);
		md.addAttribute("asondate", asondate);
		md.addAttribute("fromdate", fromdate);
		md.addAttribute("todate", todate);
		md.addAttribute("currency", currency);
		md.addAttribute("dtltype", dtltype);
		md.addAttribute("type", type);
		md.addAttribute("version", version);
		md.addAttribute("reportingTime", reportingTime);
		// md.addAttribute("reportTitle", reportServices.getReportName(reportid));

		try {
			asondate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(asondate));
			fromdate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(fromdate));
			todate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(todate));
		} catch (ParseException e) {
			e.printStackTrace();
		}

		ModelAndView mv = new ModelAndView();
		mv = regreportServices.getReportView(reportid, asondate, fromdate, todate, currency, dtltype, subreportid,
				secid, reportingTime, PageRequest.of(currentPage, pageSize), srl_no, userid, type, version);

		checkRows(mv, "reportsummary", "There is no data for " + reportName(reportid) + " on " + md.asMap().get("todate") + ".");
		return mv;

	}

	@RequestMapping(value = "{reportid}/Details", method = RequestMethod.GET)
	public ModelAndView reportDetail(@PathVariable("reportid") String reportid,
			@RequestParam(value = "instancecode", required = false) String instancecode,
			@RequestParam(value = "filter", required = false) String filter, @RequestParam("asondate") String asondate,
			@RequestParam("fromdate") String fromdate, @RequestParam("todate") String todate,
			@RequestParam("currency") String currency, @RequestParam(value = "type", required = false) String type,
			@RequestParam(value = "version", required = false) String version,
			@RequestParam(value = "subreportid", required = false) String subreportid,
			@RequestParam(value = "secid", required = false) String secid,
			@RequestParam(value = "dtltype", required = false) String dtltype,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "100") int size,
			@RequestParam(value = "reportingTime", required = false) String reportingTime, Model md,HttpServletRequest req) {

		String roleid = (String) req.getSession().getAttribute("ROLEID");
		md.addAttribute("RoleId", roleid);
		md.addAttribute("reportid", reportid);
		md.addAttribute("asondate", asondate);
		md.addAttribute("fromdate", fromdate);
		md.addAttribute("todate", todate);
		md.addAttribute("filter", filter);
		md.addAttribute("currency", currency);
		md.addAttribute("dtltype", dtltype);
		md.addAttribute("reportingTime", reportingTime);
		md.addAttribute("type", type);
		md.addAttribute("version", version);
		// md.addAttribute("instancecode", Integer.parseInt(instancecode));
		// md.addAttribute("reportTitle", reportServices.getReportName(reportid));
		md.addAttribute("displaymode", "detail");

		try {
			asondate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(asondate));
			fromdate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(fromdate));
			todate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(todate));
		} catch (ParseException e) {
			e.printStackTrace();
		}

		// logger.info("Getting ModelandView :" + reportid);
		ModelAndView mv = regreportServices.getReportDetails(reportid, instancecode, asondate, fromdate, todate,
				currency, reportingTime, dtltype, subreportid, secid, PageRequest.of(page, size), filter, type,
				version);

		checkRows(mv, "reportdetails", "There are no account details for this part of " + reportName(reportid) + " on "
				+ md.asMap().get("todate") + ".");
		return mv;
	}

	// Sends the user to the error page when the report is unknown, was not loaded, or has no rows
	private void checkRows(ModelAndView mv, String attribute, String noDataReason) {
		if (mv.getViewName() == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		// Reports with several tables use reportsummary1, reportsummary2, ...
		List<Object> tables = mv.getModel().entrySet().stream().filter(e -> e.getKey().startsWith(attribute))
				.map(Map.Entry::getValue).collect(Collectors.toList());
		if (tables.isEmpty()) {
			throw new IllegalStateException(attribute + " was not loaded for " + mv.getViewName());
		}
		if (tables.stream().allMatch(ObjectUtils::isEmpty)) {
			throw new NoDataException(noDataReason);
		}
	}

	// BRF1_1 or BRF1_1Detail -> BRF 1.1
	private static String reportName(String reportid) {
		return reportid.replace("Detail", "").replace("BRF", "BRF ").replace('_', '.');
	}

	// The page stays open during a download, so the reason goes in a header that HeaderMenu.html shows
	private ResponseEntity<ByteArrayResource> downloadError(String reportid, Exception e) {
		HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
		String message;
		if (e instanceof ResponseStatusException) {
			status = ((ResponseStatusException) e).getStatus();
			message = ((ResponseStatusException) e).getReason();
		} else if (e instanceof FileNotFoundException) {
			message = "The Excel template of " + reportName(reportid)
					+ " is missing on the server. Give this error number to your support team: "
					+ ErrorPageAttributes.log(reportid, e);
		} else {
			message = "The Excel of " + reportName(reportid)
					+ " could not be created. Give this error number to your support team: "
					+ ErrorPageAttributes.log(reportid, e);
		}
		return ResponseEntity.status(status).header("X-Error-Message", message).build();
	}

	@RequestMapping(value = "downloadExcel", method = { RequestMethod.GET, RequestMethod.POST })
	@ResponseBody
	public ResponseEntity<ByteArrayResource> BRFDownload(HttpServletResponse response,
			@RequestParam("reportid") String reportid, @RequestParam("asondate") String asondate,
			@RequestParam("fromdate") String fromdate, @RequestParam("todate") String todate,
			@RequestParam("currency") String currency, @RequestParam(value = "type", required = false) String type,
			@RequestParam(value = "version", required = false) String version,
			@RequestParam(value = "subreportid", required = false) String subreportid,
			@RequestParam(value = "secid", required = false) String secid,
			@RequestParam(value = "dtltype", required = false) String dtltype,
			@RequestParam(value = "reportingTime", required = false) String reportingTime,
			@RequestParam(value = "filename", required = false) String filename,
			@RequestParam(value = "instancecode", required = false) String instancecode,
			@RequestParam(value = "filter", required = false) String filter)
			throws SQLException, FileNotFoundException {

		response.setContentType("application/octet-stream");
		try {
			asondate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(asondate));
			fromdate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(fromdate));
			todate = dateFormat.format(new SimpleDateFormat("dd/MM/yyyy").parse(todate));
		} catch (ParseException e) {
			e.printStackTrace();
		}
		try {
			byte[] excelData = regreportServices.getDownloadFile(reportid, filename, asondate, fromdate, todate,
					currency, subreportid, secid, dtltype, reportingTime, instancecode, filter, type, version);

			if (excelData == null || excelData.length == 0) {
				logger.warn("Controller: Service returned no data. Responding with 204 No Content.");
				return ResponseEntity.noContent().build();
			}

			ByteArrayResource resource = new ByteArrayResource(excelData);

			HttpHeaders headers = new HttpHeaders();
			filename = filename + ".xls";
			headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename);

			logger.info("Controller: Sending file '{}' to client ({} bytes).", filename, excelData.length);
			return ResponseEntity.ok().headers(headers).contentLength(excelData.length)
					.contentType(MediaType.parseMediaType("application/vnd.ms-excel")).body(resource);

		} catch (Exception e) {
			return downloadError(reportid, e);
		}
	}

	/*
	 * @RequestMapping(value = "downloadDetailExcel", method = RequestMethod.GET)
	 * 
	 * @ResponseBody public ResponseEntity<ByteArrayResource>
	 * downloadDetailExcel(@RequestParam("filename") String filename,
	 * 
	 * @RequestParam("fromdate") String fromdate, @RequestParam("todate") String
	 * todate,
	 * 
	 * @RequestParam("currency") String currency, @RequestParam("dtltype") String
	 * dtltype,
	 * 
	 * @RequestParam("type") String type, @RequestParam("version") String version,
	 * Model md) {
	 * 
	 * try { System.out.println("came to controller"); byte[] data =
	 * regreportServices.getDownloadDetailFile(filename, fromdate, todate, currency,
	 * dtltype, type, version);
	 * 
	 * if (data == null || data.length == 0) { return
	 * ResponseEntity.noContent().build(); }
	 * 
	 * ByteArrayResource resource = new ByteArrayResource(data);
	 * 
	 * HttpHeaders headers = new HttpHeaders();
	 * headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" +
	 * filename + ".xls");
	 * 
	 * return ResponseEntity.ok().headers(headers).contentLength(data.length)
	 * .contentType(MediaType.parseMediaType("application/vnd.ms-excel")).body(
	 * resource);
	 * 
	 * } catch (Exception e) { e.printStackTrace(); return
	 * ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build(); } }
	 */

	@RequestMapping(value = "downloaddetailExcel", method = { RequestMethod.GET, RequestMethod.POST })
	@ResponseBody
	public ResponseEntity<ByteArrayResource> detailDownload(HttpServletResponse response,
			@RequestParam("jobId") String jobId, @RequestParam("filename") String filename)
			throws SQLException, FileNotFoundException {

		ResponseEntity<ByteArrayResource> failed = failedJobs.remove(jobId);
		if (failed != null) {
			return failed;
		}

		response.setContentType("application/octet-stream");

		try {
			byte[] excelData = null;

			excelData = regreportServices.getReport(jobId);
			;

			if (excelData == null || excelData.length == 0) {
				logger.warn("Controller: Service returned no data. Responding with 204 No Content.");
				return ResponseEntity.noContent().build();
			}

			ByteArrayResource resource = new ByteArrayResource(excelData);

			HttpHeaders headers = new HttpHeaders();
			filename = filename + ".xls";
			headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename);

			logger.info("Controller: Sending file '{}' to client ({} bytes).", filename, excelData.length);
			return ResponseEntity.ok().headers(headers).contentLength(excelData.length)
					.contentType(MediaType.parseMediaType("application/vnd.ms-excel")).body(resource);

		} catch (Exception e) {
			return downloadError(filename, e);
		}
	}

	@RequestMapping(value = "/startreport", method = { RequestMethod.GET, RequestMethod.POST })
	@ResponseBody // forces raw text instead of HTML view
	public String startReport(@RequestParam String filename, @RequestParam("fromdate") String fromdate,
			@RequestParam("todate") String todate, @RequestParam String currency,
			@RequestParam("dtltype") String dtltype, @RequestParam("type") String type,
			@RequestParam(value = "version", required = false) String version) {
		String jobId = UUID.randomUUID().toString();
		try {
			regreportServices.generateReportAsync(jobId, filename, fromdate, todate, dtltype, type, currency, version);
		} catch (Exception e) {
			failedJobs.put(jobId, downloadError(filename, e));
		}
		// RT_SLSServices.generateReportAsync(jobId, filename, reportdate,
		// currency,version);
		return jobId;
	}

	@RequestMapping(value = "/checkreport", method = { RequestMethod.GET, RequestMethod.POST })
	@ResponseBody // forces raw text instead of HTML view
	public ResponseEntity<String> checkReport(@RequestParam String jobId) {
		if (failedJobs.containsKey(jobId)) {
			// The page then asks for the file, and gets the reason instead
			return ResponseEntity.ok("READY");
		}
		byte[] report = regreportServices.getReport(jobId);
		// System.out.println("Report generation completed for: " + jobId);
		if (report == null) {
			return ResponseEntity.ok("PROCESSING");
		}
		return ResponseEntity.ok("READY");
	}

	@GetMapping("/mapped_accounts/{reportId}")
	@ResponseBody
	public ResponseEntity<List<Map<String, Object>>> getMappedAccounts(@PathVariable String reportId) {
		List<Map<String, Object>> data = regreportServices.getMappedAccounts(reportId);
		return ResponseEntity.ok(data);
	}

	@GetMapping("/unmapped_accounts/{reportId}")
	@ResponseBody
	public ResponseEntity<List<Map<String, Object>>> getUnmappedAccounts(@PathVariable String reportId) {
		List<Map<String, Object>> data = regreportServices.getUnmappedAccounts(reportId);
		return ResponseEntity.ok(data);
	}

	@GetMapping("/account/{reportId}/{foracid}")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> getAccountById(@PathVariable String reportId,
			@PathVariable String foracid) {
		return regreportServices.getAccountById(reportId, foracid).map(ResponseEntity::ok)
				.orElse(ResponseEntity.notFound().build());
	}

	@PostMapping("/update_mapping/{reportId}")
	@ResponseBody
	public ResponseEntity<String> updateMapping(@PathVariable String reportId,
			@RequestBody Map<String, Object> entityData) {
		String response = regreportServices.updateMapping(reportId, entityData);
		return ResponseEntity.ok(response);
	}

	@GetMapping("/mapped_accounts/download/{reportId}")
	public ResponseEntity<byte[]> downloadMappedAccounts(@PathVariable String reportId) throws IOException {
		byte[] excelData = regreportServices.generateExcelForMappedAccounts(reportId);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=Mapped_Accounts_" + reportId + ".xlsx")
				.contentType(MediaType.APPLICATION_OCTET_STREAM).body(excelData);
	}

	@GetMapping("/unmapped_accounts/download/{reportId}")
	public ResponseEntity<byte[]> downloadUnmappedAccounts(@PathVariable String reportId) throws IOException {
		byte[] excelData = regreportServices.generateExcelForUnmappedAccounts(reportId);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=Unmapped_Accounts_" + reportId + ".xlsx")
				.contentType(MediaType.APPLICATION_OCTET_STREAM).body(excelData);
	}
	@RequestMapping(value = "/{reportid}/Detailspage", method = { RequestMethod.GET, RequestMethod.POST })
	public ModelAndView reportDetail(@PathVariable("reportid") String reportid,
			@RequestParam(value = "asondate", required = false) String asondate, HttpServletRequest request)
			throws ParseException {

		logger.info("Report Details request: reportId={}, asondate={}", reportid, asondate);
		return regreportServices.getReportDetails(reportid, request);
	}

	@RequestMapping(value = "/{reportid}/update", method = { RequestMethod.GET, RequestMethod.POST })
	@ResponseBody
	public ResponseEntity<?> updateDetail(@PathVariable("reportid") String reportid, HttpServletRequest request) {
		return regreportServices.updateReportDetails(reportid, request);
	}

	@PostMapping("/dynamicreportverify")
	public ResponseEntity<String> handleDynamicVerification(@RequestParam("reportid") String reportid,
			@RequestParam("reportdate") String reportdate) {

		System.out.println("Report Code : " + reportid);
		System.out.println("Report Date : " + reportdate);
		return regreportServices.VerifyReport(reportid, reportdate);
	}
	
}
