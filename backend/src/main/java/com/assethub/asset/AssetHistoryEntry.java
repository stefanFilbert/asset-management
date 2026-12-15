package com.assethub.asset;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** One change in an asset's timeline (FR-AST-06), taken from the audit log without the IP address. */
public record AssetHistoryEntry(OffsetDateTime at, String actorName, String action, JsonNode before, JsonNode after) {
}
