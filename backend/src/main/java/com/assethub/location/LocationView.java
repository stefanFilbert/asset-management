package com.assethub.location;

public record LocationView(long id, Long parentId, LocationKind kind, String name, boolean active) {
}
