package com.bornfire.brf.controllers;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.bornfire.brf.services.SourceResourceService;

@Controller
public class SourceResourceController {

	private static final Logger logger = LoggerFactory.getLogger(SourceResourceController.class);

	@Autowired
	SourceResourceService sourceResourceService;

	// Same menu name the header checks before it shows the Source tab
	private boolean hasSourceAccess(HttpServletRequest req) {
		String domainId = (String) req.getSession().getAttribute("DOMAINID");
		return domainId != null && domainId.toUpperCase().contains("SOURCE");
	}

	@RequestMapping(value = "SourceResource", method = RequestMethod.GET)
	public String sourceResource(Model md, HttpServletRequest req) {
		if (!hasSourceAccess(req)) {
			return "redirect:/Dashboard";
		}
		md.addAttribute("menu", "Source Resource");
		md.addAttribute("reports", sourceResourceService.getReportList());
		return "SourceResource";
	}

	@RequestMapping(value = "SourceResource/AvailableDates", method = RequestMethod.GET)
	@ResponseBody
	public ResponseEntity<List<String>> availableDates(@RequestParam(value = "report", required = false) String report,
			HttpServletRequest req) {
		if (!hasSourceAccess(req)) {
			return new ResponseEntity<List<String>>(HttpStatus.FORBIDDEN);
		}
		if (!sourceResourceService.isValidReport(report)) {
			return new ResponseEntity<List<String>>(HttpStatus.BAD_REQUEST);
		}
		return ResponseEntity.ok(sourceResourceService.getAvailableDates(report));
	}

	@RequestMapping(value = "SourceResource/Download", method = RequestMethod.GET)
	public void download(@RequestParam(value = "report", required = false) String report,
			@RequestParam(value = "reportDate", required = false) String reportDate, HttpServletRequest req,
			HttpServletResponse res) throws IOException {

		if (!hasSourceAccess(req)) {
			res.sendError(HttpServletResponse.SC_FORBIDDEN, "No access to Source Resource");
			return;
		}
		if (report == null || report.isEmpty() || reportDate == null || reportDate.isEmpty()) {
			res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Report Selection and Report Date are mandatory");
			return;
		}
		if (!sourceResourceService.isValidReport(report)) {
			res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unknown report");
			return;
		}

		LocalDate date;
		try {
			date = LocalDate.parse(reportDate);
		} catch (DateTimeParseException e) {
			res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Report Date must be yyyy-MM-dd");
			return;
		}

		if (!sourceResourceService.hasData(report, date)) {
			res.sendError(HttpServletResponse.SC_NOT_FOUND, "No data for the selected date");
			return;
		}

		String userId = (String) req.getSession().getAttribute("USERID");
		String userName = (String) req.getSession().getAttribute("USERNAME");

		res.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
		res.setHeader("Content-Disposition",
				"attachment; filename=" + sourceResourceService.getFileName(report, date));

		try {
			sourceResourceService.download(report, date, userId, userName, res.getOutputStream());
		} catch (IOException | RuntimeException e) {
			logger.error("Source Resource download error", e);
			// Once bytes are sent the status cannot change, so only an unsent response gets the 500
			if (!res.isCommitted()) {
				res.reset();
				res.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Download failed");
			}
		}
	}
}
