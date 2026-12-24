package com.tomas.vetclinic.common;

import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Guards the client-supplied {@code sort} of a paginated endpoint with an explicit allow-list, so an unknown, hidden or
 * nested property (for example a password hash) is rejected with a 400 instead of failing inside the persistence layer
 * or leaking an ordering.
 */
public final class SortProperties {

	private SortProperties() {
	}

	/**
	 * Throws {@link BadRequestException} naming the first requested sort property that is not in {@code allowed}. An
	 * unsorted or unpaged request is accepted.
	 */
	public static void validate(Pageable pageable, Set<String> allowed) {
		if (pageable == null) {
			return;
		}
		for (Sort.Order order : pageable.getSort()) {
			if (!allowed.contains(order.getProperty())) {
				throw new BadRequestException("Cannot sort by '" + order.getProperty() + "'. Sortable properties: "
						+ String.join(", ", allowed.stream().sorted().toList()));
			}
		}
	}
}
