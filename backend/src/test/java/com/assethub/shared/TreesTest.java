package com.assethub.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class TreesTest {

	record Node(long id, Long parentId) {
	}

	@Test
	void collectsAllLevelsBelowInAnyOrder() {
		// grandchild listed before its parent
		var all = List.of(new Node(4, 3L), new Node(1, null), new Node(2, 1L), new Node(3, 2L), new Node(5, null));
		assertThat(Trees.withDescendants(2, all, Node::id, Node::parentId)).containsExactlyInAnyOrder(2L, 3L, 4L);
		assertThat(Trees.withDescendants(5, all, Node::id, Node::parentId)).containsExactly(5L);
	}

}
