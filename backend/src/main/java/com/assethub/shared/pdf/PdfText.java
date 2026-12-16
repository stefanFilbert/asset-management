package com.assethub.shared.pdf;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

/** Text on PDFBox pages with the built-in fonts: one line, fitted to a width, or wrapped. */
public final class PdfText {

	private PdfText() {
	}

	public static void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s) throws IOException {
		cs.beginText();
		cs.setFont(font, size);
		cs.newLineAtOffset(x, y);
		cs.showText(s);
		cs.endText();
	}

	/** Words onto at most {@code maxLines} lines; the last line ends with … when text is cut. */
	public static List<String> wrap(String text, PDType1Font font, float size, float width, int maxLines) throws IOException {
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
	public static String fit(String text, PDType1Font font, float size, float width) throws IOException {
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
	public static String printable(String text, PDType1Font font) {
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

	public static float width(String s, PDType1Font font, float size) throws IOException {
		return font.getStringWidth(s) / 1000 * size;
	}

}
