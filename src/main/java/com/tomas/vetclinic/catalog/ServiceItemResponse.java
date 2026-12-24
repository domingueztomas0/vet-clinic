package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;
import java.time.Instant;

public record ServiceItemResponse(Long id, String code, String name, int durationMinutes, BigDecimal price,
		Instant createdAt) {

	public static ServiceItemResponse from(ServiceItem item) {
		return new ServiceItemResponse(item.getId(), item.getCode(), item.getName(), item.getDurationMinutes(),
				item.getPrice(), item.getCreatedAt());
	}
}
