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
public class MedicationService {

	private static final Set<String> SORTABLE = Set.of("id", "sku", "name", "dosageForm", "purchasePrice",
			"salePrice", "createdAt");

	private final MedicationRepository medicationRepository;

	public MedicationService(MedicationRepository medicationRepository) {
		this.medicationRepository = medicationRepository;
	}

	@Transactional
	public Medication create(MedicationRequest request) {
		String sku = request.sku().trim();
		if (medicationRepository.existsBySku(sku)) {
			throw skuExists(sku);
		}
		return medicationRepository.saveAndFlush(new Medication(sku, request.name().trim(),
				request.dosageForm().trim(), request.purchasePrice(), request.salePrice()));
	}

	@Transactional(readOnly = true)
	public Medication get(Long id) {
		return medicationRepository.findById(id)
				.orElseThrow(() -> new NotFoundException("Medication " + id + " not found"));
	}

	/** Lists medications, optionally keeping only those whose name contains the given text (case-insensitive). */
	@Transactional(readOnly = true)
	public Page<Medication> list(String name, Pageable pageable) {
		SortProperties.validate(pageable, SORTABLE);
		if (name == null || name.isBlank()) {
			return medicationRepository.findAll(pageable);
		}
		return medicationRepository.findByNameContainingIgnoreCase(name.trim(), pageable);
	}

	@Transactional
	public Medication update(Long id, MedicationRequest request) {
		Medication medication = get(id);
		String sku = request.sku().trim();
		if (medicationRepository.existsBySkuAndIdNot(sku, id)) {
			throw skuExists(sku);
		}
		medication.setSku(sku);
		medication.setName(request.name().trim());
		medication.setDosageForm(request.dosageForm().trim());
		medication.setPurchasePrice(request.purchasePrice());
		medication.setSalePrice(request.salePrice());
		return medicationRepository.saveAndFlush(medication);
	}

	/**
	 * Hard-deletes a medication. A medication used by a line item or a prescription answers 409 (checked explicitly
	 * first). The foreign key stays as the fallback for a row added between the check and the delete.
	 */
	@Transactional
	public void delete(Long id) {
		Medication medication = get(id);
		if (medicationRepository.isReferenced(id)) {
			throw referenced(medication);
		}
		try {
			medicationRepository.delete(medication);
			medicationRepository.flush();
		}
		catch (DataIntegrityViolationException ex) {
			throw referenced(medication);
		}
	}

	private ConflictException referenced(Medication medication) {
		return new ConflictException("Medication " + medication.getSku() + " is referenced and cannot be deleted");
	}

	private ConflictException skuExists(String sku) {
		return new ConflictException("A medication with SKU " + sku + " already exists");
	}
}
