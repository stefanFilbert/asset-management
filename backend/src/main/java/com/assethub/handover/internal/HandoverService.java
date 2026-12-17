package com.assethub.handover.internal;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.imageio.ImageIO;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.AssetGroup;
import com.assethub.handover.Bast;
import com.assethub.notification.NotificationApi;
import com.assethub.organisation.OrganisationApi;
import com.assethub.settings.SettingsApi;
import com.assethub.shared.time.AppTime;
import com.assethub.shared.web.Problems;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * BAST documents (FR-CHK-03…05): numbering, the PDF, the signing link and the signature evidence. A check-out BAST
 * waits for its receiver, who opens the emailed link after SSO and signs; the signed PDF and its SHA-256 are stored
 * as they were signed. A return BAST, or a check-out to a location, is recorded as signed by the staff member.
 */
@Service
public class HandoverService {

	/** How long a signing link works; a new link can be sent at any time. */
	static final long LINK_DAYS = 14;

	/** A drawn signature as a base64 PNG data URL; about 200 kB of image. */
	static final int MAX_SIGNATURE_CHARS = 300_000;

	private static final SecureRandom RANDOM = new SecureRandom();

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.forLanguageTag("id"));

	private final HandoverRepository repository;

	private final AccessApi access;

	private final OrganisationApi organisation;

	private final NotificationApi notifications;

	private final AuditLog auditLog;

	private final SettingsApi settings;

	private final String publicUrl;

	HandoverService(HandoverRepository repository, AccessApi access, OrganisationApi organisation,
			NotificationApi notifications, AuditLog auditLog, SettingsApi settings,
			@Value("${assethub.public-url}") String publicUrl) {
		this.repository = repository;
		this.settings = settings;
		this.access = access;
		this.organisation = organisation;
		this.notifications = notifications;
		this.auditLog = auditLog;
		this.publicUrl = publicUrl.replaceAll("/+$", "");
	}

	/** A check-out BAST waiting for the receiver's signature; the link is emailed after commit. Returns its id. */
	@Transactional(propagation = Propagation.MANDATORY)
	public long requestSignature(Bast bast, long receiverEmployeeId) {
		var number = nextNumber(bast.group());
		var token = newToken();
		long id = repository.insertWaiting(number, bast, receiverEmployeeId, sha256(token.getBytes()), expiry(),
				access.currentUser().username());
		auditLog.record(AuditAction.CREATE, "handover_document", String.valueOf(id), null, Map.of("number", number, "asset", bast.assetTag()));
		sendLink(repository.find(id, false).orElseThrow(), token);
		return id;
	}

	/** A BAST recorded at once with the current staff member as signer (FR-CHK-06). Returns its id. */
	@Transactional(propagation = Propagation.MANDATORY)
	public long recordByStaff(Bast bast, boolean checkOut) {
		var user = access.currentUser();
		var number = nextNumber(bast.group());
		var now = now();
		var direction = checkOut ? "OUT" : "IN";
		var signature = new BastPdf.Signature(null, null, name(user.name(), user.username()), user.email(), now, null);
		var pdf = BastPdf.render(settings.letterhead(), number, direction, now, bast, signature);
		long id = repository.insertSigned(number, direction, bast, now, pdf, sha256(pdf), evidence(signature, "RECORDED", null), user.username());
		auditLog.record(AuditAction.CREATE, "handover_document", String.valueOf(id), null, Map.of("number", number, "asset", bast.assetTag()));
		return id;
	}

	/** A new link for a waiting BAST; the old one stops working. 409 NOT_WAITING when it is signed or void. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void resendLink(long id) {
		var token = newToken();
		if (!repository.newToken(id, sha256(token.getBytes()), expiry())) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_WAITING", "This BAST is not waiting for a signature.");
		}
		sendLink(repository.find(id, false).orElseThrow(), token);
	}

	/** When the asset comes back before the BAST was signed. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void voidIfWaiting(long id) {
		if (repository.voidIfWaiting(id)) {
			auditLog.record(AuditAction.STATUS_CHANGE, "handover_document", String.valueOf(id), Map.of("status", "WAITING"), Map.of("status", "VOID"));
		}
	}

	@Transactional // not read-only: the receiver's first sign-in links their employee record
	public SigningView open(String token) {
		return view(receiverDoc(token, false), true);
	}

	/** The stored signed PDF, or the unsigned document to read before signing. */
	@Transactional // not read-only: the receiver's first sign-in links their employee record
	public Pdf pdfByToken(String token) {
		return pdf(receiverDoc(token, false));
	}

	/**
	 * Signs with a drawn signature (PNG data URL) or, for people who cannot draw one, a typed name. The identity is the
	 * signed-in user, who must be the receiver (FR-AUTH-06, FR-CHK-05).
	 */
	@Transactional
	public SigningView sign(String token, String drawn, String typedName, String ip, String userAgent) {
		return sign(receiverDoc(token, true), true, drawn, typedName, ip, userAgent);
	}

	/** A BAST opened in the app by its receiver (FR-ESS-02). The emailed link's expiry does not apply: SSO is the proof. */
	@Transactional // not read-only: the receiver's first sign-in links their employee record
	public SigningView openMine(long id) {
		return view(myDoc(id, false), false);
	}

	@Transactional // not read-only: the receiver's first sign-in links their employee record
	public Pdf pdfMine(long id) {
		return pdf(myDoc(id, false));
	}

	/** Signs in the app, as {@link #sign(String, String, String, String, String)} but by document id. */
	@Transactional
	public SigningView signMine(long id, String drawn, String typedName, String ip, String userAgent) {
		return sign(myDoc(id, true), false, drawn, typedName, ip, userAgent);
	}

	private SigningView sign(HandoverRepository.Doc doc, boolean byLink, String drawn, String typedName, String ip, String userAgent) {
		if (!doc.status().equals("WAITING")) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_WAITING", "This BAST is not waiting for a signature.");
		}
		if (byLink && doc.tokenExpiresAt().isBefore(OffsetDateTime.now())) {
			throw Problems.of(HttpStatus.GONE, "LINK_EXPIRED", "This link has expired. Ask for a new one.");
		}
		byte[] image = drawn == null || drawn.isBlank() ? null : png(drawn);
		var typed = typedName == null || typedName.isBlank() ? null : typedName.strip();
		if (image == null && typed == null) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "SIGNATURE_REQUIRED", "Draw your signature or type your name.");
		}
		var user = access.currentUser();
		var now = now();
		var signature = new BastPdf.Signature(image, image == null ? typed : null, name(user.name(), user.username()), user.email(), now, ip);
		var pdf = BastPdf.render(settings.letterhead(), doc.number(), doc.direction(), doc.createdAt(), doc.content(),
				signature);
		var evidence = evidence(signature, image == null ? "TYPED" : "DRAWN", userAgent);
		evidence.put("subject", user.subject());
		evidence.put("channel", byLink ? "LINK" : "APP");
		repository.sign(doc.id(), pdf, sha256(pdf), evidence, now);
		auditLog.record(AuditAction.SIGN, "asset", String.valueOf(doc.assetId()), null, Map.of("bast", doc.number()));
		return view(repository.find(doc.id(), false).orElseThrow(), byLink);
	}

	/** For staff with the check-out permission for the asset's group. */
	@Transactional(readOnly = true)
	public Pdf pdf(long id) {
		var doc = repository.find(id, false).orElseThrow(() -> Problems.notFound("BAST", id));
		var scopes = access.currentUser().scopes(Permission.ASSET_CHECKOUT);
		if (!scopes.contains(Scope.ALL) && !scopes.contains(Scope.valueOf(doc.content().group().name()))) {
			throw Problems.notFound("BAST", id);
		}
		return pdf(doc);
	}

	public record Pdf(String fileName, byte[] content) {
	}

	private Pdf pdf(HandoverRepository.Doc doc) {
		var bytes = doc.pdf() != null ? doc.pdf() : BastPdf.render(settings.letterhead(), doc.number(),
				doc.direction(), doc.createdAt(), doc.content(), null);
		return new Pdf(doc.number().replace('/', '-') + ".pdf", bytes);
	}

	/** The document behind a link, for its receiver only; others get 404 so links cannot be probed. */
	private HandoverRepository.Doc receiverDoc(String token, boolean forUpdate) {
		var doc = repository.findByTokenHash(sha256(token.getBytes()), forUpdate).orElseThrow(() -> Problems.notFound("BAST link", "given"));
		var me = organisation.employeeOf(access.currentUser());
		if (me.isEmpty() || !Long.valueOf(me.get().id()).equals(doc.receiverEmployeeId())) {
			throw Problems.of(HttpStatus.FORBIDDEN, "NOT_RECEIVER", "This BAST is for someone else. Sign in with your own account.");
		}
		return doc;
	}

	/** A BAST whose receiver is the signed-in user; anyone else gets 404. */
	private HandoverRepository.Doc myDoc(long id, boolean forUpdate) {
		var me = organisation.employeeOf(access.currentUser());
		return repository.find(id, forUpdate)
			.filter(d -> me.isPresent() && Long.valueOf(me.get().id()).equals(d.receiverEmployeeId()))
			.orElseThrow(() -> Problems.notFound("BAST", id));
	}

	/** {@code byLink}: opened through the emailed link, whose expiry then counts. */
	private SigningView view(HandoverRepository.Doc d, boolean byLink) {
		return new SigningView(d.id(), d.number(), d.status(), d.content(), d.createdAt(), d.tokenExpiresAt(),
				byLink && d.tokenExpiresAt() != null && d.tokenExpiresAt().isBefore(OffsetDateTime.now()), d.signedAt(), d.sha256());
	}

	private void sendLink(HandoverRepository.Doc doc, String token) {
		var receiver = organisation.employee(doc.receiverEmployeeId()).orElseThrow();
		if (receiver.email() == null || receiver.email().isBlank()) {
			return; // no email on file: the receiver signs in the app, where self-service lists the pending BAST
		}
		var b = doc.content();
		var url = publicUrl + "/sign/" + token;
		var until = DAY.format(doc.tokenExpiresAt().atZoneSameInstant(AppTime.ZONE));
		notifications.email(receiver.email(), "BAST " + doc.number() + ": mohon tanda tangan / please sign", """
				Halo %1$s,

				%2$s menyerahkan aset %3$s (%4$s) kepada Anda. Mohon periksa dan tanda tangani Berita Acara Serah Terima \
				%5$s sebelum %6$s:
				%7$s

				Hello %1$s,

				%2$s has handed asset %3$s (%4$s) over to you. Please check and sign handover record %5$s before %6$s:
				%7$s

				AssetHub
				""".formatted(receiver.name(), b.giverName(), b.assetTag(), b.assetName(), doc.number(), until, url));
	}

	/** BAST/IT/2026/12/0001; company assets use GA (FR-CHK-03). */
	private String nextNumber(AssetGroup group) {
		var prefix = "BAST/%s/%s".formatted(group == AssetGroup.IT ? "IT" : "GA",
				DateTimeFormatter.ofPattern("yyyy/MM").format(OffsetDateTime.now(AppTime.ZONE)));
		return "%s/%04d".formatted(prefix, repository.nextSeq(prefix));
	}

	/** A drawn signature: a PNG of sensible size. */
	private static byte[] png(String dataUrl) {
		var base64 = dataUrl.startsWith("data:image/png;base64,") ? dataUrl.substring("data:image/png;base64,".length()) : dataUrl;
		try {
			if (base64.length() > MAX_SIGNATURE_CHARS) throw new IllegalArgumentException("too large");
			var bytes = Base64.getDecoder().decode(base64);
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
			if (image == null || image.getWidth() > 2000 || image.getHeight() > 1000) throw new IllegalArgumentException("not a PNG");
			return bytes;
		}
		catch (IllegalArgumentException | IOException e) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE", "The signature must be a PNG image up to 2000 × 1000 pixels.");
		}
	}

	private static Map<String, Object> evidence(BastPdf.Signature s, String method, String userAgent) {
		var e = new LinkedHashMap<String, Object>();
		e.put("method", method);
		e.put("name", s.signerName());
		e.put("email", s.signerEmail());
		e.put("typedName", s.typedName());
		e.put("at", s.at().toString());
		e.put("ip", s.ip());
		e.put("userAgent", userAgent);
		return e;
	}

	private static String newToken() {
		var bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static OffsetDateTime expiry() {
		return now().plusDays(LINK_DAYS);
	}

	/** Microseconds, as Postgres stores them, so the time in the PDF equals the stored one. */
	private static OffsetDateTime now() {
		return OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
	}

	private static String name(String name, String username) {
		return name == null || name.isBlank() ? username : name;
	}

}
