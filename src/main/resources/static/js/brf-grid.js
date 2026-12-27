/*
 * Turns a plain report table into the shared report grid. To use it on a report:
 *   1. add class "brf-grid" to the table, and "brf-grid-box" to the scrolling div around it
 *   2. add class "brf-total" to the grand total row, if there is one
 *   3. load this file
 * It expects ROW, ID and description as the first three columns (ID like 8, 8.1, 8.1.3).
 */
(function () {
	'use strict';

	var GREY = /#b3b6b9|rgb\(179,\s*182,\s*185\)/i;

	// 165285 -> 165,285. The digits are never converted to a number, so large balances keep every digit.
	function addCommas(text) {
		var parts = text.split('.');
		parts[0] = parts[0].replace(/\B(?=(\d{3})+(?!\d))/g, ',');
		return parts.join('.');
	}

	function styleValue(cell) {
		var css = cell.getAttribute('style') || '';
		var text = cell.textContent.trim();

		if (GREY.test(css)) {
			// A calculated cell is right aligned; a cell the form blocks has only the grey background
			cell.classList.add(/text-align/i.test(css) ? 'brf-calc' : 'brf-blocked');
		}
		if (/^-?\d+(\.\d+)?$/.test(text)) {
			if (Number(text) === 0) {
				cell.classList.add('brf-zero');
			}
			cell.textContent = addCommas(text);
		}
	}

	function addFold(row, children) {
		var button = document.createElement('button');
		button.type = 'button';
		button.className = 'brf-fold';
		button.setAttribute('aria-expanded', 'true');
		button.setAttribute('aria-label', 'Show or hide the lines of ' + row.cells[2].textContent.trim());
		button.addEventListener('click', function () {
			var open = button.getAttribute('aria-expanded') !== 'true';
			button.setAttribute('aria-expanded', String(open));
			children.forEach(function (child) {
				child.hidden = !open;
			});
		});
		row.cells[2].insertBefore(button, row.cells[2].firstChild);
	}

	function setUp(table) {
		var sections = [];

		Array.prototype.forEach.call(table.querySelectorAll('tbody > tr'), function (row) {
			if (row.cells.length < 4) {
				return;
			}
			var depth = row.cells[1].textContent.trim().split('.').length - 1;

			for (var i = 3; i < row.cells.length; i++) {
				styleValue(row.cells[i]);
			}
			if (depth === 0) {
				row.classList.add('brf-section');
				sections.push({ row: row, children: [] });
			} else {
				row.cells[2].style.paddingLeft = (9 + depth * 20) + 'px';
				if (sections.length) {
					sections[sections.length - 1].children.push(row);
				}
			}
		});

		sections.forEach(function (section) {
			if (section.children.length) {
				addFold(section.row, section.children);
			}
		});
	}

	document.addEventListener('DOMContentLoaded', function () {
		Array.prototype.forEach.call(document.querySelectorAll('table.brf-grid'), setUp);
	});
})();
