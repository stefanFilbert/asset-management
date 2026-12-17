package com.assethub.shared.pdf;

import java.io.IOException;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/** Company name and logo at the top of a document (FR-SET-03). {@code logo} is PNG or JPEG bytes, or null. */
public record Letterhead(String companyName, byte[] logo) {

	private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

	private static final float LOGO_HEIGHT = 36;

	/**
	 * Draws the logo on the left, the name beside it, and returns the y below the letterhead. {@code top} is the
	 * baseline the first title line would have used.
	 */
	public float draw(PDDocument doc, PDPageContentStream cs, float x, float top, float width) throws IOException {
		float textX = x;
		float bottom = top - 4;
		if (logo != null) {
			try {
				var image = PDImageXObject.createFromByteArray(doc, logo, "logo");
				float w = Math.min(image.getWidth() * LOGO_HEIGHT / image.getHeight(), 160);
				float h = image.getHeight() * w / image.getWidth();
				cs.drawImage(image, x, top + 14 - h, w, h);
				textX = x + w + 10;
				bottom = top + 14 - h;
			}
			catch (IOException | IllegalArgumentException e) {
				// an image PDFBox cannot read leaves the name alone; the upload check makes this rare
			}
		}
		PdfText.text(cs, BOLD, 11, textX, top, PdfText.fit(companyName, BOLD, 11, x + width - textX));
		float y = Math.min(bottom, top - 4) - 8;
		cs.moveTo(x, y);
		cs.lineTo(x + width, y);
		cs.stroke();
		return y - 22;
	}

}
