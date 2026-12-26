// Modules of the app: code is saved in the DB, name is shown to the user (same names as the header menu)
var MODULES = [
	{ code: 'admin', name: 'Admin', pages: 'User Profile, Access And Roles, Report Parameter' },
	{ code: 'BRF_Reports', name: 'BRF Reports', pages: 'Fortnightly, Monthly 1-3, Quarterly 2, Half Yearly 1, Yearly 1' },
	{ code: 'Archival', name: 'Archival', pages: 'Fortnightly, Monthly 1-3, Quarterly 2, Half Yearly 1, Yearly 1' },
	{ code: 'AUDIT_US', name: 'Audit', pages: 'User Audit, Service Audit' },
	{ code: 'SOURCE', name: 'Source', pages: 'Source Resource' }
];

// "admin,Source" -> ["admin", "source"] (lower case, so admin and Admin match)
function mdSplit(text) {
	var list = [];
	if (!text) {
		return list;
	}
	$.each(String(text).split(','), function(i, code) {
		code = $.trim(code).toLowerCase();
		if (code) {
			list.push(code);
		}
	});
	return list;
}

// Build the dropdown inside the box. allowedCodes = null shows every module
function mdFill(boxId, hiddenId, allowedCodes, selectedCodes, readOnly) {
	var allowed = allowedCodes ? mdSplit(allowedCodes.join(',')) : null;
	var selected = mdSplit(selectedCodes.join(','));
	var box = $('#' + boxId);
	box.empty().data('hidden', hiddenId).data('readonly', readOnly);

	var button = $('<button type="button" class="mod-dd-btn"></button>');
	var list = $('<div class="mod-dd-list"></div>');
	var shown = [];
	$.each(MODULES, function(i, module) {
		var key = module.code.toLowerCase();
		if (allowed && $.inArray(key, allowed) < 0) {
			return;
		}
		if ($.inArray(key, selected) >= 0) {
			shown.push(module.code);
		}
		var item = $('<label class="mod-dd-item"></label>').attr('title', module.pages);
		var tick = $('<input type="checkbox">').val(module.code);
		tick.prop('checked', $.inArray(key, selected) >= 0);
		item.append(tick).append(document.createTextNode(module.name));
		list.append(item);
	});
	if (list.children().length == 0) {
		list.append($('<small class="mod-dd-empty"></small>').text('No modules to show'));
	}

	if (readOnly) {
		box.data('codes', shown);
		button.addClass('mod-dd-readonly');
	} else {
		box.append(list);
		button.click(function() {
			list.toggle();
			mdPlace(list);
		});
		list.on('change', 'input', function() {
			mdUpdate(boxId);
		});
	}
	box.prepend(button);
	mdUpdate(boxId);
}

// Open the list upward when a scrolling parent (or the window) leaves no room below it
function mdPlace(list) {
	list.removeClass('mod-dd-up');
	var limit = $(window).height();
	list.parents().each(function() {
		var overflow = $(this).css('overflow-y');
		if (overflow == 'auto' || overflow == 'scroll' || overflow == 'hidden') {
			limit = Math.min(limit, this.getBoundingClientRect().bottom);
			return false;
		}
	});
	if (list[0].getBoundingClientRect().bottom > limit) {
		list.addClass('mod-dd-up');
	}
}

// Ticked codes of the box, in the order of MODULES
function mdSelected(boxId) {
	var box = $('#' + boxId);
	var codes = [];
	if (box.data('readonly')) {
		return box.data('codes');
	}
	box.find('input:checked').each(function() {
		codes.push($(this).val());
	});
	return codes;
}

// Refresh the hidden input and the text on the button
function mdUpdate(boxId) {
	var box = $('#' + boxId);
	var codes = mdSelected(boxId);
	var names = [];
	$.each(MODULES, function(i, module) {
		if ($.inArray(module.code.toLowerCase(), mdSplit(codes.join(','))) >= 0) {
			names.push(module.name);
		}
	});
	if (box.data('hidden') && !box.data('readonly')) {
		$('#' + box.data('hidden')).val(codes.join(','));
	}
	box.find('.mod-dd-btn').text(names.length > 0 ? names.join(', ') : 'Select modules');
}

// Disable one module and untick it
function mdSetDisabled(boxId, code, disabled) {
	var tick = $('#' + boxId).find('input').filter(function() {
		return $(this).val().toLowerCase() == code.toLowerCase();
	});
	tick.prop('disabled', disabled);
	tick.closest('label').toggleClass('mod-dd-off', disabled);
	if (disabled) {
		tick.prop('checked', false);
	}
	mdUpdate(boxId);
}

// Close an open list when the user clicks outside it or presses Esc
$(document).on('click', function(e) {
	if ($(e.target).closest('.mod-dd-list, .mod-dd-btn').length == 0) {
		$('.mod-dd-list').hide();
	}
});
$(document).on('keydown', function(e) {
	if (e.which == 27) {
		$('.mod-dd-list').hide();
	}
});
