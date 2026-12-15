/**
 * Layer 0. Email (later WhatsApp) notifications sent after commit, per-event routing rules (FR-NTF-01…03).
 */
@ApplicationModule(displayName = "Notification", allowedDependencies = { "shared", "access", "auditlog", "settings" })
package com.assethub.notification;

import org.springframework.modulith.ApplicationModule;
