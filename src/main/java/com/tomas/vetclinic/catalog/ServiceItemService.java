package com.tomas.vetclinic.catalog;

import java.util.Set;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.SortProperties;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServiceItemService {

	private static final Set<String> SORTABLE = Set.of("id", "code", "name", "durationMinutes", "price", "createdAt");

	private final ServiceItemRepository serviceItemRepository;

	public ServiceItemService(ServiceItemRepository serviceItemRepository) {
		this.serviceItemRepository = serviceItemRepository;
	}

	@Transactional
	public ServiceItem create(ServiceItemRequest request) {
		String code = request.code().trim();
		if (serviceItemRepository.existsByCode(code)) {
			throw codeExists(code);
		}
		return serviceItemRepository.saveAndFlush(
				new ServiceItem(code, request.name().trim(), request.durationMinutes(), request.price()));
	}

	@Transactional(readOnly = true)
	public ServiceItem get(Long id) {
		return serviceItemRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Service " + id + " not found"));
	}

	/** Lists services, optionally keeping only those whose name contains the given text (case-insensitive). */
	@Transactional(readOnly = true)
	public Page<ServiceItem> list(String name, Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		if (name == null || name.isBlank()) {
			return serviceItemRepository.findAll(pageable);
		}
		return serviceItemRepository.findByNameContainingIgnoreCase(name.trim(), pageable);
	}

	@Transactional
	public ServiceItem update(Long id, ServiceItemRequest request) {
		ServiceItem item = get(id);
		String code = request.code().trim();
		if (serviceItemRepository.existsByCodeAndIdNot(code, id)) {
			throw codeExists(code);
		}
		item.setCode(code);
		item.setName(request.name().trim());
		item.setDurationMinutes(request.durationMinutes());
		item.setPrice(request.price());
		return serviceItemRepository.saveAndFlush(item);
	}

	/**
	 * Hard-deletes a service. When line items reference it, the foreign key rejects the delete and the result is a 409
	 * (the explicit reference check is wired together with line items).
	 */
	@Transactional
	public void delete(Long id) {
		ServiceItem item = get(id);
		try {
			serviceItemRepository.delete(item);
			serviceItemRepository.flush();
		}
		catch (DataIntegrityViolationException ex) {
			throw new ConflictException("Service " + item.getCode() + " is referenced and cannot be deleted");
		}
	}

	private ConflictException codeExists(String code) {
		return new ConflictException("A service with code " + code + " already exists");
	}
}
