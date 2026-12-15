package com.assethub.organisation;

import java.util.List;

public record DepartmentView(long id, String code, String name, Long parentId, Long headEmployeeId, String headName,
		Long backupApproverId, String backupApproverName, boolean headAway, String costCentre, List<Long> siteIds,
		boolean active) {
}
