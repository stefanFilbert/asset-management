package com.assethub.handover.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

import com.assethub.handover.Bast;
import com.assethub.shared.pdf.Letterhead;
import com.assethub.shared.pdf.PdfText;
import com.assethub.shared.time.AppTime;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;

/** The BAST as an A4 PDF in Indonesian with English (FR-CHK-03), unsigned or with the signature and its evidence. */
final class BastPdf {

	/** How it was signed. {@code image} is the drawn signature as PNG; both it and {@code typedName} are null when staff recorded it. */
	record Signature(byte[] image, String typedName, String signerName, String signerEmail, OffsetDateTime at, String ip) {
	}

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.forLanguageTag("id"));

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM yyyy HH.mm 'WIB'", Locale.forLanguageTag("id"));

	private static final float MARGIN = 50;

	private BastPdf() {
	}

	static byte[] render(Letterhead letterhead, String number, String direction, OffsetDateTime createdAt, Bast b, Signature signature) {
		var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
		var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
		var italic = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);
		boolean out = direction.equals("OUT");
		try (var doc = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
			var page = new PDPage(PDRectangle.A4);
			doc.addPage(page);
			float width = PDRectangle.A4.getWidth() - 2 * MARGIN;
			try (var cs = new PDPageContentStream(doc, page)) {
				float y = letterhead.draw(doc, cs, MARGIN, PDRectangle.A4.getHeight() - MARGIN - 14, width);
				PdfText.text(cs, bold, 14, MARGIN, y, out ? "BERITA ACARA SERAH TERIMA ASET" : "BERITA ACARA PENGEMBALIAN ASET");
				y -= 16;
				PdfText.text(cs, italic, 10, MARGIN, y, out ? "Asset handover record" : "Asset return record");
				y -= 24;
				PdfText.text(cs, regular, 10, MARGIN, y, "Nomor / Number: " + number);
				PdfText.text(cs, regular, 10, MARGIN + width / 2 + 40, y, "Tanggal / Date: " + DATE.format(createdAt.atZoneSameInstant(AppTime.ZONE)));
				y -= 28;

				var rows = new ArrayList<String[]>();
				rows.add(new String[] {"Yang menyerahkan / Handed over by", b.giverName()});
				rows.add(new String[] {"Yang menerima / Received by", b.receiverName()});
				rows.add(new String[] {"Tag aset / Asset tag", b.assetTag()});
				rows.add(new String[] {"Nama / Name", b.assetName()});
				rows.add(new String[] {"Merek, model / Brand, model", join(b.brand(), b.model())});
				rows.add(new String[] {"Nomor seri / Serial number", b.serial()});
				rows.add(new String[] {"Kondisi / Condition", condition(b.condition())});
				rows.add(new String[] {"Kelengkapan / Accessories", b.accessories()});
				rows.add(new String[] {"Lokasi / Location", b.location()});
				if (b.dueBack() != null) rows.add(new String[] {"Dikembalikan paling lambat / Due back", DATE.format(b.dueBack())});
				rows.add(new String[] {"Catatan / Notes", b.notes()});
				float labelWidth = 190;
				for (var row : rows) {
					var lines = PdfText.wrap(row[1] == null || row[1].isBlank() ? "-" : row[1], regular, 10, width - labelWidth, 4);
					PdfText.text(cs, bold, 9, MARGIN, y, row[0]);
					for (var line : lines) {
						PdfText.text(cs, regular, 10, MARGIN + labelWidth, y, line);
						y -= 14;
					}
					y -= 4;
				}

				y -= 10;
				var statement = out
						? "Dengan ini penerima menyatakan telah menerima aset di atas dalam kondisi seperti tercantum dan bertanggung jawab atas penggunaannya. / The receiver confirms receipt of the asset above in the stated condition and takes responsibility for its use."
						: "Aset di atas telah dikembalikan dalam kondisi seperti tercantum. / The asset above has been returned in the stated condition.";
				for (var line : PdfText.wrap(statement, regular, 10, width, 6)) {
					PdfText.text(cs, regular, 10, MARGIN, y, line);
					y -= 14;
				}

				y -= 20;
				boolean recorded = signature != null && signature.image() == null && signature.typedName() == null;
				PdfText.text(cs, bold, 10, MARGIN, y, out && !recorded ? "Tanda tangan penerima / Receiver's signature" : "Dicatat oleh / Recorded by");
				y -= 8;
				float box = 80;
				cs.addRect(MARGIN, y - box, 220, box);
				cs.stroke();
				if (signature == null) {
					PdfText.text(cs, italic, 10, MARGIN + 10, y - box / 2, "Belum ditandatangani / Not signed yet");
				}
				else if (signature.image() != null) {
					var image = LosslessFactory.createFromImage(doc, ImageIO.read(new ByteArrayInputStream(signature.image())));
					float scale = Math.min(210f / image.getWidth(), (box - 10) / image.getHeight());
					cs.drawImage(image, MARGIN + 5, y - box + 5, image.getWidth() * scale, image.getHeight() * scale);
				}
				else {
					PdfText.text(cs, italic, 16, MARGIN + 10, y - box / 2, PdfText.fit(signature.typedName() == null ? signature.signerName()
							: signature.typedName(), italic, 16, 200));
				}
				y -= box + 16;
				if (signature != null) {
					List<String> evidence = List.of(
							(recorded ? "Oleh / By: " : "Ditandatangani secara elektronik oleh / Signed electronically by: ")
									+ signature.signerName() + (signature.signerEmail() == null ? "" : " <" + signature.signerEmail() + ">"),
							"Waktu / Time: " + TIME.format(signature.at().atZoneSameInstant(AppTime.ZONE)) + (signature.ip() == null ? "" : ", IP " + signature.ip()),
							"Identitas dari SSO perusahaan; hash SHA-256 dokumen ini tersimpan di AssetHub. / Identity from company SSO; this document's SHA-256 hash is kept in AssetHub.");
					for (var e : evidence) {
						for (var line : PdfText.wrap(e, regular, 8, width, 3)) {
							PdfText.text(cs, regular, 8, MARGIN, y, line);
							y -= 11;
						}
					}
				}
			}
			doc.save(bytes);
			return bytes.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String condition(String code) {
		return switch (code) {
			case "GOOD" -> "Baik / Good";
			case "FAIR" -> "Cukup / Fair";
			case "POOR" -> "Kurang / Poor";
			case "BROKEN" -> "Rusak / Broken";
			default -> code;
		};
	}

		private static String join(String a, String b) {
		if (a == null || a.isBlank()) return b;
		if (b == null || b.isBlank()) return a;
		return a + " " + b;
	}

}
