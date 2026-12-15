package com.assethub.label.internal;

import java.util.Map;

import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.encoder.ByteMatrix;
import com.google.zxing.qrcode.encoder.Encoder;

/** QR matrices and SVG for asset URLs (FR-QR-01). */
public final class QrCodes {

	/** Quiet zone around the code, in modules, as the QR standard asks. */
	static final int QUIET_ZONE = 4;

	private QrCodes() {
	}

	/** Error correction M survives a scratched or slightly dirty label. */
	static ByteMatrix matrix(String text) {
		try {
			return Encoder.encode(text, ErrorCorrectionLevel.M, Map.of(EncodeHintType.CHARACTER_SET, "UTF-8")).getMatrix();
		}
		catch (WriterException e) {
			throw new IllegalArgumentException("Cannot encode QR: " + text, e);
		}
	}

	/** One path of dark modules on a white square, quiet zone included. */
	public static String svg(String text) {
		var m = matrix(text);
		int size = m.getWidth() + 2 * QUIET_ZONE;
		var path = new StringBuilder();
		for (int y = 0; y < m.getHeight(); y++) {
			for (int x = 0; x < m.getWidth(); x++) {
				if (m.get(x, y) == 1) {
					path.append('M').append(x + QUIET_ZONE).append(' ').append(y + QUIET_ZONE).append("h1v1h-1z");
				}
			}
		}
		return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 %d %d\" shape-rendering=\"crispEdges\">".formatted(size, size)
				+ "<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#000\" d=\"" + path + "\"/></svg>";
	}

}
