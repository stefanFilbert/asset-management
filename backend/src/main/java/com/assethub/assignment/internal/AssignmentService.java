package com.assethub.assignment.internal;

import java.time.LocalDate;
import java.util.HashMap;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.asset.AssetApi;
import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetStatus;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.CategoryApi;
import com.assethub.handover.Bast;
import com.assethub.handover.HandoverApi;
import com.assethub.location.LocationApi;
import com.assethub.location.LocationView;
import com.assethub.notification.NotificationApi;
import com.assethub.organisation.EmployeeStatus;
import com.assethub.organisation.EmployeeView;
import com.assethub.organisation.OrganisationApi;
import com.assethub.shared.time.AppTime;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.jooq.Condition;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Check-out and check-in (FR-CHK-01, 02, 06, 07). A check-out to an employee waits for their signature on the BAST
 * when the category requires it (FR-CAT-05); other check-outs, and every check-in, are recorded by the staff member.
 */
@Service
public class AssignmentService {

	private final AssignmentRepository repository;

	private final AssetApi assets;

	private final HandoverApi handovers;

	private final CategoryApi categories;

	private final OrganisationApi organisation;

	private final LocationApi locations;

	private final NotificationApi notifications;

	private final AccessApi access;

	private final AuditLog auditLog;

	AssignmentService(AssignmentRepository repository, AssetApi assets, HandoverApi handovers, CategoryApi categories,
			OrganisationApi organisation, LocationApi locations, NotificationApi notifications, AccessApi access, AuditLog auditLog) {
		this.repository = repository;
		this.assets = assets;
		this.handovers = handovers;
		this.categories = categories;
		this.organisation = organisation;
		this.locations = locations;
		this.notifications = notifications;
		this.access = access;
		this.auditLog = auditLog;
	}

	public record CheckOut(String assetTag, Long employeeId, Long locationId, AssignmentType type, LocalDate dueBack,
			AssetCondition condition, String accessories, String notes) {
	}

	public record CheckIn(AssetStatus target, Long locationId, AssetCondition condition, String accessories, String notes) {
	}

	@Transactional
	public AssignmentView checkOut(CheckOut in) {
		if (in.employeeId() == null && in.locationId() == null) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "RECEIVER_REQUIRED", "Choose an employee, a location, or both.");
		}
		if (in.type() == AssignmentType.LOAN && (in.dueBack() == null || in.dueBack().isBefore(today()))) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_DUE_BACK", "A loan needs a return date from today on.");
		}
		EmployeeView employee = null;
		if (in.employeeId() != null) {
			employee = organisation.employee(in.employeeId()).filter(e -> e.status() == EmployeeStatus.ACTIVE)
				.orElseThrow(() -> Problems.of(HttpStatus.BAD_REQUEST, "INACTIVE_EMPLOYEE", "The employee must exist and be active."));
		}
		var asset = assets.checkOut(in.assetTag(), in.employeeId(), in.locationId(), in.condition());
		var dueBack = in.type() == AssignmentType.LOAN ? in.dueBack() : null;
		var bast = new Bast(asset.group(), asset.id(), asset.tag(), asset.name(), asset.brand(), asset.model(), asset.serial(),
				in.condition().name(), blankToNull(in.accessories()), blankToNull(in.notes()), giver(),
				employee != null ? employee.name() : path(asset.locationId()), path(asset.locationId()), dueBack);
		boolean sign = employee != null && categories.detail(asset.categoryId()).effectiveBastRequired();
		long documentId = sign ? handovers.requestSignature(bast, employee.id()) : handovers.recordByStaff(bast, true);
		long id = repository.insert(new AssignmentRepository.NewAssignment(asset.id(), asset.group(), in.employeeId(),
				asset.locationId(), in.type(), dueBack, in.condition(), blankToNull(in.accessories()), blankToNull(in.notes()),
				documentId, access.currentUser().username()));
		var view = repository.find(id).orElseThrow();
		auditLog.record(AuditAction.CREATE, "assignment", String.valueOf(id), null, view);
		return view;
	}

	@Transactional
	public AssignmentView checkIn(long id, CheckIn in) {
		var before = visible(id);
		if (before.checkedInAt() != null) {
			throw Problems.of(HttpStatus.CONFLICT, "ALREADY_CHECKED_IN", "This asset has already been checked in.");
		}
		var asset = assets.checkIn(before.assetTag(), in.target(), in.locationId(), in.condition());
		var bast = new Bast(asset.group(), asset.id(), asset.tag(), asset.name(), asset.brand(), asset.model(), asset.serial(),
				in.condition().name(), blankToNull(in.accessories()), blankToNull(in.notes()),
				before.employeeName() != null ? before.employeeName() : before.locationName(), giver(), path(asset.locationId()), null);
		handovers.voidIfWaiting(before.outDocumentId());
		long documentId = handovers.recordByStaff(bast, false);
		if (!repository.checkIn(id, in.condition(), blankToNull(in.accessories()), blankToNull(in.notes()), documentId,
				access.currentUser().username())) {
			throw Problems.of(HttpStatus.CONFLICT, "ALREADY_CHECKED_IN", "This asset has already been checked in.");
		}
		var after = repository.find(id).orElseThrow();
		auditLog.record(AuditAction.UPDATE, "assignment", String.valueOf(id), before, after);
		return after;
	}

	@Transactional(readOnly = true)
	public PageResponse<AssignmentView> search(AssignmentTab tab, String q, String assetTag, int page, int size) {
		Condition where = AssignmentRepository.tab(tab, today()).and(scope());
		if (q != null && !q.isBlank()) where = where.and(AssignmentRepository.text(q));
		if (assetTag != null && !assetTag.isBlank()) where = where.and(AssignmentRepository.assetTag(assetTag.strip()));
		return repository.search(where, tab == AssignmentTab.HISTORY, page, size);
	}

	@Transactional
	public void resendLink(long id) {
		var a = visible(id);
		if (a.checkedInAt() != null) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_WAITING", "This BAST is not waiting for a signature.");
		}
		handovers.resendLink(a.outDocumentId());
	}

	/** Emails the holder of an overdue loan (FR-CHK-07). */
	@Transactional(readOnly = true)
	public void remind(long id) {
		var a = visible(id);
		if (a.checkedInAt() != null || a.dueBack() == null || !a.dueBack().isBefore(today())) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_OVERDUE", "Only an overdue loan can be reminded.");
		}
		var email = a.employeeId() == null ? null : organisation.employee(a.employeeId()).map(EmployeeView::email).orElse(null);
		if (email == null || email.isBlank()) {
			throw Problems.of(HttpStatus.CONFLICT, "NO_EMAIL", "The holder has no email address.");
		}
		notifications.email(email, "Pengingat pengembalian / Return reminder: " + a.assetTag(), """
				Halo %1$s,

				Aset %2$s (%3$s) seharusnya dikembalikan pada %4$s. Mohon segera kembalikan ke tim aset.

				Hello %1$s,

				Asset %2$s (%3$s) was due back on %4$s. Please return it to the asset team.

				AssetHub
				""".formatted(a.employeeName(), a.assetTag(), a.assetName(), a.dueBack()));
	}

	/** One assignment within the user's check-out scope; others are 404. */
	private AssignmentView visible(long id) {
		var a = repository.find(id).orElseThrow(() -> Problems.notFound("Assignment", id));
		var scopes = access.currentUser().scopes(Permission.ASSET_CHECKOUT);
		if (!scopes.contains(Scope.ALL) && !scopes.contains(Scope.valueOf(a.group().name()))) {
			throw Problems.notFound("Assignment", id);
		}
		return a;
	}

	private Condition scope() {
		var scopes = access.currentUser().scopes(Permission.ASSET_CHECKOUT);
		if (scopes.contains(Scope.ALL)) return DSL.trueCondition();
		return AssignmentRepository.groups(scopes.stream().filter(s -> s == Scope.IT || s == Scope.COMPANY).map(Scope::name).toList());
	}

	private String giver() {
		var user = access.currentUser();
		return user.name() == null || user.name().isBlank() ? user.username() : user.name();
	}

	/** "Site / Floor / Room", or null. */
	private String path(Long locationId) {
		if (locationId == null) return null;
		var byId = new HashMap<Long, LocationView>();
		for (var l : locations.all()) byId.put(l.id(), l);
		var path = new StringBuilder();
		for (var l = byId.get(locationId); l != null; l = l.parentId() == null ? null : byId.get(l.parentId())) {
			path.insert(0, path.isEmpty() ? l.name() : l.name() + " / ");
		}
		return path.toString();
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	private static LocalDate today() {
		return LocalDate.now(AppTime.ZONE);
	}

}
