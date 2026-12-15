/**
 * Layer 0. SSO via Keycloak (JWT resource server), roles, permissions, department/type scope conditions for jOOQ, role-permission matrix (FR-AUTH-01…06, FR-SET-01).
 */
@ApplicationModule(displayName = "Access", allowedDependencies = { "shared", "auditlog" })
package com.assethub.access;

import org.springframework.modulith.ApplicationModule;
