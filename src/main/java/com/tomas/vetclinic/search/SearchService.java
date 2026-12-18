package com.tomas.vetclinic.search;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.common.QuerySupport;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Searches active owners and pets.
 *
 * <p>{@code q} is matched against all four fields (OR). The specific parameters narrow the result (AND):
 * owner name, phone and pet name are case-insensitive "contains" matches, the chip number is exact. Only
 * active owners and active pets of active owners are returned.
 */
@Service
public class SearchService {

	static final int MAX_RESULTS = 50;

	private final OwnerRepository ownerRepository;
	private final PetRepository petRepository;

	public SearchService(OwnerRepository ownerRepository, PetRepository petRepository) {
		this.ownerRepository = ownerRepository;
		this.petRepository = petRepository;
	}

	@Transactional(readOnly = true)
	public SearchResponse search(String q, String ownerName, String phone, String petName, String chip) {
		String qValue = trimToNull(q);
		String ownerNameValue = trimToNull(ownerName);
		String phoneValue = trimToNull(phone);
		String petNameValue = trimToNull(petName);
		String chipValue = trimToNull(chip);
		if (qValue == null && ownerNameValue == null && phoneValue == null && petNameValue == null
				&& chipValue == null) {
			throw new BadRequestException("At least one of q, ownerName, phone, petName or chip is required");
		}

		boolean useQ = qValue != null;
		String qPattern = QuerySupport.containsPattern(qValue);
		String ownerPattern = QuerySupport.containsPattern(ownerNameValue);
		String phonePattern = QuerySupport.containsPattern(phoneValue);
		String petPattern = QuerySupport.containsPattern(petNameValue);
		String chipExact = chipValue == null ? "" : chipValue;
		Pageable limit = PageRequest.of(0, MAX_RESULTS);

		List<Pet> pets = petRepository.search(useQ, qPattern, qValue == null ? "" : qValue, ownerPattern,
				phonePattern, petPattern, chipExact, limit);
		List<Owner> owners = ownerRepository.search(useQ, qPattern, ownerPattern, phonePattern, petPattern,
				chipExact, limit);

		Map<Long, List<Pet>> petsByOwner = owners.isEmpty() ? Map.of()
				: petRepository.findActiveByOwnerIds(owners.stream().map(Owner::getId).toList()).stream()
						.collect(Collectors.groupingBy(pet -> pet.getOwner().getId()));

		return new SearchResponse(
				pets.stream().map(SearchResponse.PetMatch::from).toList(),
				owners.stream()
						.map(owner -> SearchResponse.OwnerMatch.from(owner,
								petsByOwner.getOrDefault(owner.getId(), List.of())))
						.toList());
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
