package com.assethub.stockopname.internal;

import java.time.LocalDate;
import java.util.List;

import com.assethub.category.AssetGroup;

/** An opname in progress with the locations the signed-in user may scan. */
public record MyOpnameView(long id, String name, LocalDate periodStart, LocalDate periodEnd, AssetGroup group,
		List<OpnameView.LocationProgress> locations) {
}
