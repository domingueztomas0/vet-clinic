package com.tomas.vetclinic.catalog;

import com.tomas.vetclinic.appointment.LineItemRepository;
import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.QuerySupport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServiceItemService {

	private final ServiceItemRepository repository;
	private final LineItemRepository lineItemRepository;

	public ServiceItemService(ServiceItemRepository repository, LineItemRepository lineItemRepository) {
		this.repository = repository;
		this.lineItemRepository = lineItemRepository;
	}

	@Transactional
	public ServiceItemResponse create(ServiceItemRequest request) {
		String code = request.code().trim();
		if (repository.existsByCode(code)) {
			throw codeTaken(code);
		}
		ServiceItem item = new ServiceItem(code, request.name().trim(), request.durationMinutes(), request.price());
		return ServiceItemResponse.from(repository.saveAndFlush(item));
	}

	@Transactional(readOnly = true)
	public ServiceItemResponse get(Long id) {
		return ServiceItemResponse.from(find(id));
	}

	@Transactional(readOnly = true)
	public Page<ServiceItemResponse> list(String name, Pageable pageable) {
		return repository.searchByName(QuerySupport.containsPattern(name), pageable)
				.map(ServiceItemResponse::from);
	}

	@Transactional
	public ServiceItemResponse update(Long id, ServiceItemRequest request) {
		ServiceItem item = find(id);
		String code = request.code().trim();
		if (repository.existsByCodeAndIdNot(code, id)) {
			throw codeTaken(code);
		}
		item.update(code, request.name().trim(), request.durationMinutes(), request.price());
		return ServiceItemResponse.from(repository.saveAndFlush(item));
	}

	/**
	 * Hard-deletes a service. A service used by a line item is rejected with 409. The database foreign key is the
	 * safety net (flushed here so a conflict surfaces inside the request).
	 */
	@Transactional
	public void delete(Long id) {
		ServiceItem item = find(id);
		if (lineItemRepository.existsByServiceId(id)) {
			throw new ConflictException("Service " + id + " is used by a line item and cannot be deleted");
		}
		repository.delete(item);
		repository.flush();
	}

	private ServiceItem find(Long id) {
		return repository.findById(id)
				.orElseThrow(() -> new NotFoundException("Service " + id + " not found"));
	}

	private ConflictException codeTaken(String code) {
		return new ConflictException("Service code '" + code + "' is already in use");
	}
}
