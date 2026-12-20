package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;

public record LineItemResponse(
		Long id,
		Long serviceId,
		Long medicationId,
		String name,
		int quantity,
		BigDecimal unitPrice,
		BigDecimal lineTotal,
		Long performerId) {

	static LineItemResponse from(LineItem item) {
		boolean isService = item.getService() != null;
		return new LineItemResponse(item.getId(),
				isService ? item.getService().getId() : null,
				isService ? null : item.getMedication().getId(),
				isService ? item.getService().getName() : item.getMedication().getName(),
				item.getQuantity(), item.getUnitPrice(), item.getLineTotal(), item.getPerformer().getId());
	}
}
