/**
 * Layer 3. BAST PDF and numbering, signing links, signature evidence (FR-CHK-03…05, FR-ESS-02).
 */
@ApplicationModule(displayName = "Handover (BAST)", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset" })
package com.assethub.handover;

import org.springframework.modulith.ApplicationModule;
