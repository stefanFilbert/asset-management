package com.assethub.label.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class LabelPdfTest {

	@Test
	void oneScannableLabelPerAssetOnFiftyByTwentyFiveMillimetres() throws Exception {
		var pdf = LabelPdf.render(List.of(
				new LabelPdf.Label("https://assets.example.co.id/a/AST-LPT-00001", "AST-LPT-00001", "Laptop Dell Latitude 5440"),
				new LabelPdf.Label("https://assets.example.co.id/a/AST-FUR-12345", "AST-FUR-12345",
						"Kursi rapat 会议椅 ergonomis dengan sandaran tinggi warna hitam untuk ruang direksi lantai 3")),
				"PT Contoh Indonesia");

		try (var doc = Loader.loadPDF(pdf)) {
			assertThat(doc.getNumberOfPages()).isEqualTo(2);
			var box = doc.getPage(0).getMediaBox();
			assertThat(box.getWidth() / 72 * 25.4).isCloseTo(50, org.assertj.core.data.Offset.offset(0.01));
			assertThat(box.getHeight() / 72 * 25.4).isCloseTo(25, org.assertj.core.data.Offset.offset(0.01));

			var text = new PDFTextStripper().getText(doc);
			assertThat(text).contains("AST-LPT-00001", "Laptop Dell", "PT Contoh Indonesia", "Kursi rapat ???");

			// Render at printer resolution and scan the code back
			for (int page = 0; page < 2; page++) {
				var image = new PDFRenderer(doc).renderImageWithDPI(page, 300);
				var pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
				var bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels)));
				assertThat(new QRCodeReader().decode(bitmap).getText())
					.isEqualTo(page == 0 ? "https://assets.example.co.id/a/AST-LPT-00001" : "https://assets.example.co.id/a/AST-FUR-12345");
			}
		}
	}

	@Test
	void svgHasQuietZoneAndOnlyDarkModulesInThePath() {
		var svg = QrCodes.svg("https://x/a/T-00001");
		int size = QrCodes.matrix("https://x/a/T-00001").getWidth() + 8;
		assertThat(svg).startsWith("<svg").contains("viewBox=\"0 0 %d %d\"".formatted(size, size)).contains("M4 4h1v1h-1z");
	}

}
