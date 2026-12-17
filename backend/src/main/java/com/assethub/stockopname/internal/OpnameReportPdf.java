package com.assethub.stockopname.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.assethub.category.AssetGroup;
import com.assethub.shared.pdf.Letterhead;
import com.assethub.shared.pdf.PdfText;
import com.assethub.shared.time.AppTime;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** The closing report of an opname (FR-AUD-09), A4 in Indonesian with English, as many pages as the lists need. */
final class OpnameReportPdf {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.forLanguageTag("id"));

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM yyyy HH.mm 'WIB'", Locale.forLanguageTag("id"));

	private static final float MARGIN = 50;

	private static final float LINE = 14;

	private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

	private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

	private static final PDType1Font ITALIC = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);

	private static final Map<String, String> RESULTS = Map.of(
			"NOT_SCANNED", "Tidak dipindai / Not scanned",
			"MISSING", "Hilang / Missing",
			"WRONG_LOCATION", "Salah lokasi / Wrong location",
			"DAMAGED", "Rusak / Damaged",
			"NOT_REGISTERED", "Tidak terdaftar / Not registered",
			"SERIAL_DIFFERS", "Serial berbeda / Serial differs");

	private final PDDocument doc = new PDDocument();

	private final float width = PDRectangle.A4.getWidth() - 2 * MARGIN;

	private PDPageContentStream cs;

	private float y;

	private OpnameReportPdf() {
	}

	static byte[] render(Letterhead letterhead, OpnameView o, OffsetDateTime closedAt, String closedBy, BigDecimal accuracy,
			List<OpnameRepository.ReportRow> rows) {
		var pdf = new OpnameReportPdf();
		try (pdf.doc; var bytes = new ByteArrayOutputStream()) {
			pdf.write(letterhead, o, closedAt, closedBy, accuracy, rows);
			pdf.cs.close();
			pdf.doc.save(bytes);
			return bytes.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void write(Letterhead letterhead, OpnameView o, OffsetDateTime closedAt, String closedBy, BigDecimal accuracy,
			List<OpnameRepository.ReportRow> rows) throws IOException {
		newPage();
		y = letterhead.draw(doc, cs, MARGIN, y, width);
		PdfText.text(cs, BOLD, 14, MARGIN, y, "LAPORAN STOCK OPNAME");
		y -= 16;
		PdfText.text(cs, ITALIC, 10, MARGIN, y, "Stock opname report");
		y -= 24;
		field("Nama / Name", o.name());
		field("Periode / Period", DATE.format(o.periodStart()) + " – " + DATE.format(o.periodEnd()));
		field("Kelompok / Group", o.group() == null ? "IT & GA" : o.group() == AssetGroup.IT ? "IT" : "GA");
		field("Dimulai / Started", o.startedAt() == null ? "-" : TIME.format(o.startedAt().atZoneSameInstant(AppTime.ZONE)));
		field("Ditutup / Closed", TIME.format(closedAt.atZoneSameInstant(AppTime.ZONE)) + " oleh / by " + closedBy);
		int expected = o.locations().stream().mapToInt(OpnameView.LocationProgress::expected).sum();
		int found = o.locations().stream().mapToInt(OpnameView.LocationProgress::found).sum();
		int verified = o.locations().stream().mapToInt(OpnameView.LocationProgress::verified).sum();
		field("Akurasi / Accuracy", accuracy == null ? "-" : accuracy.toPlainString() + " %  (" + found + " / " + expected + ")");
		field("Terverifikasi / Verified", verified + " / " + expected);
		y -= 10;

		heading("Per lokasi / By location");
		float[] cols = { 0, 250, 305, 360, 410 };
		row(BOLD, cols, "Lokasi / Location", "Expected", "Verified", "Found", "Akurasi / Accuracy");
		for (var l : o.locations()) {
			row(REGULAR, cols, l.locationName() == null ? "-" : l.locationName(), String.valueOf(l.expected()),
					String.valueOf(l.verified()), String.valueOf(l.found()),
					l.expected() == 0 ? "-" : OpnameService.percent(l.found(), l.expected()).toPlainString() + " %");
		}
		y -= 10;

		heading("Selisih / Mismatches (" + rows.size() + ")");
		if (rows.isEmpty()) {
			line(ITALIC, "Tidak ada selisih. / No mismatches.");
			return;
		}
		var paths = new HashMap<Long, String>();
		for (var l : o.locations()) paths.put(l.locationId(), l.locationName());
		float[] mcols = { 0, 75, 180, 285, 425 };
		row(BOLD, mcols, "Tag", "Nama / Name", "Lokasi / Location", "Hasil / Result", "Tindak lanjut / Action");
		for (var r : rows) {
			row(REGULAR, mcols, r.tag(), r.name() == null ? "-" : r.name(), paths.getOrDefault(r.locationId(), "-"),
					RESULTS.getOrDefault(r.result(), r.result()), r.resolution() == null ? "-" : r.resolution().name());
		}
	}

	private void field(String label, String value) throws IOException {
		PdfText.text(cs, BOLD, 10, MARGIN, y, label);
		PdfText.text(cs, REGULAR, 10, MARGIN + 140, y, PdfText.fit(value, REGULAR, 10, width - 140));
		y -= LINE;
	}

	private void heading(String text) throws IOException {
		room(3 * LINE);
		PdfText.text(cs, BOLD, 11, MARGIN, y, text);
		y -= LINE + 2;
	}

	private void line(PDType1Font font, String text) throws IOException {
		room(LINE);
		PdfText.text(cs, font, 9, MARGIN, y, text);
		y -= LINE;
	}

	/** One table row; each cell is cut to the space before the next column. */
	private void row(PDType1Font font, float[] cols, String... cells) throws IOException {
		room(LINE);
		for (int i = 0; i < cells.length; i++) {
			float cellWidth = (i + 1 < cols.length ? cols[i + 1] : width) - cols[i] - 6;
			PdfText.text(cs, font, 8, MARGIN + cols[i], y, PdfText.fit(cells[i], font, 8, cellWidth));
		}
		y -= LINE - 2;
	}

	private void room(float needed) throws IOException {
		if (y - needed < MARGIN) newPage();
	}

	private void newPage() throws IOException {
		if (cs != null) cs.close();
		var page = new PDPage(PDRectangle.A4);
		doc.addPage(page);
		cs = new PDPageContentStream(doc, page);
		y = PDRectangle.A4.getHeight() - MARGIN - 14;
	}

}
