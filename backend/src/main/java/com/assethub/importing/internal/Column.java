package com.assethub.importing.internal;

import java.util.Arrays;
import java.util.Optional;

/**
 * The standard columns of the import template, in template order. Custom fields follow as {@code custom.<key>}, so
 * a field key can never be mistaken for a standard column. Lengths match the asset table.
 */
enum Column {

	CATEGORY("category", 0, "Category code or name. Blank: the category the template was made for.",
			"Kode atau nama kategori. Kosong: kategori template ini."),
	NAME("name", 160, "Required. Asset name.", "Wajib. Nama aset."),
	BRAND("brand", 80, "Brand.", "Merek."),
	MODEL("model", 120, "Model.", "Model."),
	SERIAL("serial", 80, "Serial number; unique within the category.", "Nomor seri; unik dalam kategori."),
	HOSTNAME("hostname", 63, "Hostname (IT assets).", "Hostname (aset TI)."),
	CONDITION("condition", 0, "GOOD, FAIR, POOR or BROKEN. Blank: GOOD.", "GOOD, FAIR, POOR atau BROKEN. Kosong: GOOD."),
	LOCATION("location", 0, "Full path as on the Lists sheet, e.g. Head Office / 2F / Room 201, or a name used once.",
			"Jalur lengkap seperti di sheet Lists, mis. Kantor Pusat / 2F / Ruang 201, atau nama yang unik."),
	DEPARTMENT("department", 0, "Department code or name, as on the Lists sheet.", "Kode atau nama departemen, seperti di sheet Lists."),
	PURCHASE_COST("purchase_cost", 0, "Amount, e.g. 15000000, 15.000.000 or 1,250.50.", "Jumlah, mis. 15000000, 15.000.000 atau 1.250,50."),
	PURCHASE_CURRENCY("purchase_currency", 0, "IDR or USD. Blank: IDR.", "IDR atau USD. Kosong: IDR."),
	PURCHASE_DATE("purchase_date", 0, "A date cell, YYYY-MM-DD or DD/MM/YYYY.", "Sel tanggal, YYYY-MM-DD atau DD/MM/YYYY."),
	VENDOR("vendor", 160, "Vendor.", "Vendor."),
	PO_NUMBER("po_number", 64, "Purchase order number.", "Nomor PO."),
	WARRANTY_END("warranty_end", 0, "A date cell, YYYY-MM-DD or DD/MM/YYYY.", "Sel tanggal, YYYY-MM-DD atau DD/MM/YYYY."),
	DEPRECIATION_METHOD("depreciation_method", 0, "STRAIGHT_LINE, DECLINING_BALANCE or NONE. Blank: the category default.",
			"STRAIGHT_LINE, DECLINING_BALANCE atau NONE. Kosong: bawaan kategori."),
	USEFUL_LIFE_MONTHS("useful_life_months", 0, "Whole months, 1 to 600; only with a depreciation method other than NONE.",
			"Bulan bulat, 1 sampai 600; hanya dengan metode penyusutan selain NONE.");

	static final String CUSTOM = "custom.";

	final String key;

	/** Most characters for text columns; 0 for the others. */
	final int maxLength;

	final String help;

	final String helpId;

	Column(String key, int maxLength, String help, String helpId) {
		this.key = key;
		this.maxLength = maxLength;
		this.help = help;
		this.helpId = helpId;
	}

	static Optional<Column> of(String key) {
		return Arrays.stream(values()).filter(c -> c.key.equals(key)).findFirst();
	}

}
