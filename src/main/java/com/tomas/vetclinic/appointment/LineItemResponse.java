package com.tomas.vetclinic.appointment;

import java.math.BigDecimal;

import com.tomas.vetclinic.catalog.Medication;
import com.tomas.vetclinic.catalog.ServiceItem;
import com.tomas.vetclinic.employee.Employee;

/** A line item as returned by the API: ids and names only. Exactly one of the service and medication pairs is set. */
public record LineItemResponse(
		Long id,
		Long serviceId,
		String serviceName,
		Long medicationId,
		String medicationName,
		int quantity,
		BigDecimal unitPrice,
		BigDecimal lineTotal,
		Long performerId,
		String performerName) {

	static LineItemResponse from(LineItem item) {
		ServiceItem service = item.getService();
		Medication medication = item.getMedication();
		Employee performer = item.getPerformer();
		return new LineItemResponse(item.getId(), service == null ? null : service.getId(),
				service == null ? null : service.getName(), medication == null ? null : medication.getId(),
				medication == null ? null : medication.getName(), item.getQuantity(), item.getUnitPrice(),
				item.getLineTotal(), performer.getId(), performer.getFullName());
	}
}
