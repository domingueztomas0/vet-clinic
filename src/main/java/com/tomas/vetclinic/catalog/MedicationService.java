package com.tomas.vetclinic.catalog;

import com.tomas.vetclinic.common.ConflictException;
import com.tomas.vetclinic.common.NotFoundException;
import com.tomas.vetclinic.common.QuerySupport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MedicationService {

	private final MedicationRepository repository;

	public MedicationService(MedicationRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public MedicationResponse create(MedicationRequest request) {
		String sku = request.sku().trim();
		if (repository.existsBySku(sku)) {
			throw skuTaken(sku);
		}
		Medication medication = new Medication(sku, request.name().trim(), normalize(request.dosageForm()),
				request.purchasePrice(), request.salePrice());
		return MedicationResponse.from(repository.saveAndFlush(medication));
	}

	@Transactional(readOnly = true)
	public MedicationResponse get(Long id) {
		return MedicationResponse.from(find(id));
	}

	@Transactional(readOnly = true)
	public Page<MedicationResponse> list(String name, Pageable pageable) {
		return repository.searchByName(QuerySupport.containsPattern(name), pageable)
				.map(MedicationResponse::from);
	}

	@Transactional
	public MedicationResponse update(Long id, MedicationRequest request) {
		Medication medication = find(id);
		String sku = request.sku().trim();
		if (repository.existsBySkuAndIdNot(sku, id)) {
			throw skuTaken(sku);
		}
		medication.update(sku, request.name().trim(), normalize(request.dosageForm()), request.purchasePrice(),
				request.salePrice());
		return MedicationResponse.from(repository.saveAndFlush(medication));
	}

	/**
	 * Hard-deletes a medication. A medication referenced by other records is rejected with 409 by the
	 * database foreign key (flushed here so the conflict surfaces inside the request).
	 */
	@Transactional
	public void delete(Long id) {
		Medication medication = find(id);
		repository.delete(medication);
		repository.flush();
	}

	private Medication find(Long id) {
		return repository.findById(id)
				.orElseThrow(() -> new NotFoundException("Medication " + id + " not found"));
	}

	private ConflictException skuTaken(String sku) {
		return new ConflictException("Medication SKU '" + sku + "' is already in use");
	}

	private String normalize(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
