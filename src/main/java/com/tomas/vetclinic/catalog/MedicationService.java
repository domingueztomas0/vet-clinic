package com.tomas.vetclinic.catalog;

import com.tomas.vetclinic.appointment.LineItemRepository;
import com.tomas.vetclinic.appointment.PrescriptionRepository;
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
	private final LineItemRepository lineItemRepository;
	private final PrescriptionRepository prescriptionRepository;

	public MedicationService(MedicationRepository repository, LineItemRepository lineItemRepository,
			PrescriptionRepository prescriptionRepository) {
		this.repository = repository;
		this.lineItemRepository = lineItemRepository;
		this.prescriptionRepository = prescriptionRepository;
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
	 * Hard-deletes a medication. A medication used by a line item or a prescription is rejected with 409. The
	 * database foreign key is the safety net (flushed here so a conflict surfaces inside the request).
	 */
	@Transactional
	public void delete(Long id) {
		Medication medication = find(id);
		if (lineItemRepository.existsByMedicationId(id) || prescriptionRepository.existsByMedicationId(id)) {
			throw new ConflictException(
					"Medication " + id + " is used by a line item or prescription and cannot be deleted");
		}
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
