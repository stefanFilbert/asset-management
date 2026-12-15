package com.assethub.label.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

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
					text(cs, bold, 8, x, y, fit(label.tag(), bold, 8, textWidth));
					for (var line : wrap(label.name(), regular, 6.5f, textWidth, 3)) {
						y -= 8;
						text(cs, regular, 6.5f, x, y, line);
					}
					text(cs, regular, 5.5f, x, MARGIN + 1, fit(companyLine, regular, 5.5f, textWidth));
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

	private static void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s) throws IOException {
		cs.beginText();
		cs.setFont(font, size);
		cs.newLineAtOffset(x, y);
		cs.showText(s);
		cs.endText();
	}

	/** Words onto at most {@code maxLines} lines; the last line ends with … when text is cut. */
	static List<String> wrap(String text, PDType1Font font, float size, float width, int maxLines) throws IOException {
		var lines = new ArrayList<String>();
		var line = new StringBuilder();
		for (var word : printable(text, font).split("\\s+")) {
			var candidate = line.isEmpty() ? word : line + " " + word;
			if (width(candidate, font, size) <= width) {
				line.setLength(0);
				line.append(candidate);
				continue;
			}
			if (!line.isEmpty()) lines.add(line.toString());
			line.setLength(0);
			line.append(word);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		if (lines.size() > maxLines) {
			lines = new ArrayList<>(lines.subList(0, maxLines));
			lines.set(maxLines - 1, lines.get(maxLines - 1) + "…");
		}
		var fitted = new ArrayList<String>();
		for (var l : lines) fitted.add(fit(l, font, size, width));
		return fitted;
	}

	/** Cuts with … until the text fits the width. */
	static String fit(String text, PDType1Font font, float size, float width) throws IOException {
		var s = printable(text, font);
		if (width(s, font, size) <= width) return s;
		while (!s.isEmpty() && width(s + "…", font, size) > width) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "…";
	}

	/**
	 * shortcut: the built-in Helvetica only has Latin characters, so others print as "?"; embed a Unicode font
	 * if names in other scripts appear.
	 */
	static String printable(String text, PDType1Font font) {
		var out = new StringBuilder();
		text.codePoints().forEach(cp -> {
			var ch = new String(Character.toChars(cp));
			try {
				font.encode(ch);
				out.append(ch);
			}
			catch (IOException | IllegalArgumentException e) {
				out.append('?');
			}
		});
		return out.toString();
	}

	private static float width(String s, PDType1Font font, float size) throws IOException {
		return font.getStringWidth(s) / 1000 * size;
	}

}
