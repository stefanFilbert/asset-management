package com.assethub.depreciation.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.asset.AssetApi;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.AssetGroup;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.time.AppTime;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.jooq.Condition;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Monthly depreciation (FR-DPR-02/03). Months are calculated in order and only after they end: the first month may
 * be any ended month (earlier months are caught up from the purchase date), each later month needs the month before
 * it closed. An open month may be calculated again, for example after correcting a cost; a closed month never changes.
 */
@Service
public class DepreciationService {

	private final DepreciationRepository repository;

	private final AccessApi access;

	private final AssetApi assets;

	private final AuditLog auditLog;

	DepreciationService(DepreciationRepository repository, AccessApi access, AssetApi assets, AuditLog auditLog) {
		this.repository = repository;
		this.access = access;
		this.assets = assets;
		this.auditLog = auditLog;
	}

	public DepreciationOverview overview() {
		var periods = repository.periods(viewGroups());
		var lastEnded = lastEnded();
		String next = null;
		if (periods.isEmpty()) {
			next = lastEnded.toString();
		}
		else if (periods.getFirst().closedAt() != null) {
			var after = YearMonth.parse(periods.getFirst().period()).plusMonths(1);
			next = after.isAfter(lastEnded) ? null : after.toString();
		}
		return new DepreciationOverview(periods, next, lastEnded.toString());
	}

	public PageResponse<EntryView> entries(String period, AssetGroup group, String q, int page, int size) {
		Condition where = DepreciationRepository.groups(viewGroups());
		if (group != null) where = where.and(DepreciationRepository.group(group));
		if (q != null && !q.isBlank()) where = where.and(DepreciationRepository.text(q));
		return repository.entries(month(period).atDay(1), where, page, size);
	}

	/** Calculating touches every asset, so it needs the ALL scope. */
	@Transactional
	public PeriodView calculate(String period) {
		requireAllScope();
		var month = month(period);
		calculate(month, access.currentUser().username());
		return view(month);
	}

	/** For the monthly job: calculates the month that just ended when the order allows it, otherwise does nothing. */
	@Transactional
	public boolean calculateIfDue(YearMonth month) {
		repository.lock();
		var latest = repository.latest();
		boolean due = latest.isEmpty()
				|| latest.get().closed() && YearMonth.from(latest.get().period()).plusMonths(1).equals(month);
		if (due) {
			calculate(month, null);
		}
		return due;
	}

	private void calculate(YearMonth month, String by) {
		if (month.isAfter(lastEnded())) {
			throw Problems.of(HttpStatus.CONFLICT, "MONTH_NOT_ENDED", month + " has not ended yet.");
		}
		repository.lock();
		var latest = repository.latest();
		var existing = repository.find(month.atDay(1));
		if (existing.isPresent() && existing.get().closed()) {
			throw Problems.of(HttpStatus.CONFLICT, "PERIOD_CLOSED", month + " is closed and cannot change.");
		}
		if (latest.isPresent() && existing.isEmpty()) {
			var last = YearMonth.from(latest.get().period());
			if (!latest.get().closed()) {
				throw Problems.of(HttpStatus.CONFLICT, "PREVIOUS_PERIOD_OPEN", "Close " + last + " first.");
			}
			if (!last.plusMonths(1).equals(month)) {
				throw Problems.of(HttpStatus.CONFLICT, "PERIOD_OUT_OF_ORDER", "The next month to calculate is " + last.plusMonths(1) + ".");
			}
		}

		var entries = new ArrayList<DepreciationRepository.Entry>();
		var previous = month.minusMonths(1);
		for (var in : repository.inputs(month)) {
			var b = in.basis();
			BigDecimal opening;
			BigDecimal yearOpening;
			if (in.lastPeriod() != null && YearMonth.from(in.lastPeriod()).equals(previous)) {
				opening = in.lastAccumulated();
				yearOpening = month.getMonthValue() == 1 ? opening
						: in.decemberAccumulated() != null ? in.decemberAccumulated()
						: DepreciationCalculator.opening(b, YearMonth.of(month.getYear() - 1, 12)).accumulated();
			}
			else if (in.lastAccumulated() != null && in.lastAccumulated().compareTo(b.cost()) >= 0) {
				continue; // written off in an earlier month
			}
			else {
				// first month for this asset (go-live, or it left draft): catch up from the purchase month
				var o = DepreciationCalculator.opening(b, previous);
				opening = o.accumulated();
				yearOpening = o.yearOpening();
			}
			var line = DepreciationCalculator.month(b, month, opening, yearOpening);
			if (line != null) {
				entries.add(new DepreciationRepository.Entry(in.assetId(), in.group(), in.currency(), b.cost(), line));
			}
		}
		var totals = totals(entries);
		repository.store(month, entries, totals, OffsetDateTime.now(), by);
		auditLog.record(existing.isPresent() ? AuditAction.UPDATE : AuditAction.CREATE, "depreciation_period", month.toString(),
				null, Map.of("assets", entries.size(), "totals", totals));
	}

	/** Closes the latest month; its entries never change after this. */
	@Transactional
	public PeriodView close(String period) {
		requireAllScope();
		var month = month(period);
		repository.lock();
		var existing = repository.find(month.atDay(1)).orElseThrow(() -> Problems.notFound("Depreciation period", month));
		if (existing.closed()) {
			throw Problems.of(HttpStatus.CONFLICT, "PERIOD_CLOSED", month + " is already closed.");
		}
		repository.close(month.atDay(1), OffsetDateTime.now(), access.currentUser().username());
		var view = view(month);
		auditLog.record(AuditAction.STATUS_CHANGE, "depreciation_period", month.toString(), Map.of("closed", false),
				Map.of("closed", true));
		return view;
	}

	/**
	 * Book value on a date (FR-DPR-03): the book value at the end of the latest stored month that ended on or before
	 * it. For readers who may see the asset's cost (FR-AST-04).
	 */
	public AssetDepreciationView asset(String tag, LocalDate at) {
		var asset = assets.findVisible(List.of(tag)).stream().findFirst()
			.orElseThrow(() -> Problems.notFound("Asset", tag));
		var costScopes = access.currentUser().scopes(Permission.ASSET_COST_VIEW);
		if (!costScopes.contains(Scope.ALL) && !costScopes.contains(Scope.valueOf(asset.group().name()))) {
			throw Problems.of(HttpStatus.FORBIDDEN, "COSTS_HIDDEN", "You may not see this asset's cost and book value.");
		}
		var day = at == null ? LocalDate.now(AppTime.ZONE) : at;
		var entries = repository.assetEntries(asset.id());
		BigDecimal bookValue = null;
		for (var e : entries) {
			if (!YearMonth.parse(e.period()).atEndOfMonth().isAfter(day)) {
				bookValue = e.bookValue();
				break;
			}
		}
		var cost = asset.purchaseCost();
		if (bookValue == null && cost != null && asset.purchaseDate() != null && !asset.purchaseDate().isAfter(day)) {
			boolean depreciates = asset.depreciationMethod() != null && asset.depreciationMethod() != DepreciationMethod.NONE;
			var first = entries.isEmpty() ? null : entries.getLast();
			// nothing depreciated before the first stored month, so until then the book value is the cost
			if (!depreciates || first != null && first.accumulated().compareTo(first.amount()) == 0) {
				bookValue = cost;
			}
		}
		return new AssetDepreciationView(asset.tag(), asset.depreciationMethod(), asset.usefulLifeMonths(),
				asset.purchaseCurrency() == null ? null : asset.purchaseCurrency().name(), cost, day, bookValue, entries);
	}

	private static List<DepreciationRepository.GroupTotal> totals(List<DepreciationRepository.Entry> entries) {
		var totals = new TreeMap<String, DepreciationRepository.GroupTotal>();
		for (var e : entries) {
			var l = e.line();
			totals.merge(e.group() + " " + e.currency(),
					new DepreciationRepository.GroupTotal(e.group(), e.currency(), 1, e.cost(), l.amount(), l.accumulated(), l.bookValue()),
					(a, b) -> new DepreciationRepository.GroupTotal(a.group(), a.currency(), a.assets() + b.assets(), a.cost().add(b.cost()),
							a.amount().add(b.amount()), a.accumulated().add(b.accumulated()), a.bookValue().add(b.bookValue())));
		}
		return List.copyOf(totals.values());
	}

	private PeriodView view(YearMonth month) {
		return repository.periods(viewGroups()).stream()
			.filter(p -> p.period().equals(month.toString()))
			.findFirst()
			.orElseThrow();
	}

	private static YearMonth lastEnded() {
		return YearMonth.now(AppTime.ZONE).minusMonths(1);
	}

	private static YearMonth month(String period) {
		try {
			return YearMonth.parse(period);
		}
		catch (DateTimeParseException e) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "Give the month as yyyy-MM, for example 2026-11.");
		}
	}

	private void requireAllScope() {
		if (!access.currentUser().scopes(Permission.DEPRECIATION_MANAGE).contains(Scope.ALL)) {
			throw Problems.of(HttpStatus.FORBIDDEN, "OUT_OF_SCOPE", "Calculating and closing months needs the ALL scope.");
		}
	}

	/** The asset groups the reader may see depreciation of. */
	private Set<AssetGroup> viewGroups() {
		var scopes = access.currentUser().scopes(Permission.DEPRECIATION_VIEW);
		if (scopes.contains(Scope.ALL)) return EnumSet.allOf(AssetGroup.class);
		var groups = EnumSet.noneOf(AssetGroup.class);
		for (var s : scopes) if (s == Scope.IT || s == Scope.COMPANY) groups.add(AssetGroup.valueOf(s.name()));
		return groups;
	}

}
