package com.assethub.label.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import com.assethub.shared.pdf.PdfText;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Label PDF, one label per page, for a roll label printer (FR-QR-02). Default stock 50 × 25 mm: QR on the left,
 * tag, name and company line on the right.
 */
public final class LabelPdf {

	private static final float MM = 72f / 25.4f;

	private static final float WIDTH = 50 * MM;

	private static final float HEIGHT = 25 * MM;

	private static final float MARGIN = 1.5f * MM;

	private static final float QR_SIZE = HEIGHT - 2 * MARGIN;

	private LabelPdf() {
	}

	public record Label(String url, String tag, String name) {
	}

	public static byte[] render(List<Label> labels, String companyLine) {
		var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
		var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
		try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
			for (var label : labels) {
				var page = new PDPage(new PDRectangle(WIDTH, HEIGHT));
				doc.addPage(page);
				try (var cs = new PDPageContentStream(doc, page)) {
					drawQr(cs, label.url());
					float x = MARGIN + QR_SIZE + 1.5f * MM;
					float textWidth = WIDTH - x - MARGIN;
					float y = HEIGHT - MARGIN - 8;
					PdfText.text(cs, bold, 8, x, y, PdfText.fit(label.tag(), bold, 8, textWidth));
					for (var line : PdfText.wrap(label.name(), regular, 6.5f, textWidth, 3)) {
						y -= 8;
						PdfText.text(cs, regular, 6.5f, x, y, line);
					}
					PdfText.text(cs, regular, 5.5f, x, MARGIN + 1, PdfText.fit(companyLine, regular, 5.5f, textWidth));
				}
			}
			doc.save(out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * Dark modules as filled squares. The label edge and the 1.5 mm gap to the text act as the quiet zone.
	 * shortcut: about 2 modules of quiet zone instead of 4 on 25 mm stock; check scanning on the real printer (SRS §8 risk 6).
	 */
	private static void drawQr(PDPageContentStream cs, String url) throws IOException {
		var m = QrCodes.matrix(url);
		float module = QR_SIZE / m.getWidth();
		float top = HEIGHT - MARGIN;
		for (int y = 0; y < m.getHeight(); y++) {
			for (int x = 0; x < m.getWidth(); x++) {
				if (m.get(x, y) == 1) {
					cs.addRect(MARGIN + x * module, top - (y + 1) * module, module, module);
				}
			}
		}
		cs.fill();
	}

}
