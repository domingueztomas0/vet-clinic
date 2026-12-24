package com.tomas.vetclinic.search;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.tomas.vetclinic.common.BadRequestException;
import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grouped search over active owners and pets (Assumption 17).
 *
 * <p>
 * Name and phone criteria are case-insensitive "contains" matches, the chip number is an exact match. The general
 * term {@code q} matches any of the four fields. When several criteria are given they all have to match (AND).
 * Each of the two result lists is capped at {@value #MAX_RESULTS} entries, ordered by name.
 */
@Service
public class SearchService {

	static final int MAX_RESULTS = 50;

	private static final String ANY = "";

	private final OwnerRepository ownerRepository;

	private final PetRepository petRepository;

	public SearchService(OwnerRepository ownerRepository, PetRepository petRepository) {
		this.ownerRepository = ownerRepository;
		this.petRepository = petRepository;
	}

	@Transactional(readOnly = true)
	public SearchResponse search(String q, String ownerName, String phone, String petName, String chip) {
		String term = clean(q);
		String chipTerm = clean(chip);
		String ownerNameTerm = clean(ownerName);
		String phoneTerm = clean(phone);
		String petNameTerm = clean(petName);
		if (term.isEmpty() && chipTerm.isEmpty() && ownerNameTerm.isEmpty() && phoneTerm.isEmpty()
				&& petNameTerm.isEmpty()) {
			throw new BadRequestException(
					"At least one of q, ownerName, phone, petName or chip must be provided and not blank");
		}
		String qLike = like(term);
		String ownerNameLike = like(ownerNameTerm);
		String phoneLike = like(phoneTerm);
		String petNameLike = like(petNameTerm);
		Pageable limit = PageRequest.ofSize(MAX_RESULTS);

		List<PetMatch> pets = petRepository
				.search(term, qLike, ownerNameLike, phoneLike, petNameLike, chipTerm, limit).stream()
				.map(pet -> new PetMatch(PetSummary.from(pet), OwnerSummary.from(pet.getOwner()))).toList();

		List<Owner> owners = ownerRepository.search(term, qLike, ownerNameLike, phoneLike, petNameLike, chipTerm,
				limit);
		List<Long> ownerIds = owners.stream().map(Owner::getId).toList();
		Map<Long, List<PetSummary>> petsByOwner = ownerIds.isEmpty() ? Map.of()
				: petRepository.findByOwnerIdInAndDeletedFalseOrderByNameAscIdAsc(ownerIds).stream()
						.collect(Collectors.groupingBy(pet -> pet.getOwner().getId(),
								Collectors.mapping(PetSummary::from, Collectors.toList())));
		List<OwnerMatch> ownerMatches = owners.stream()
				.map(owner -> new OwnerMatch(OwnerSummary.from(owner), petsByOwner.getOrDefault(owner.getId(), List.of())))
				.toList();

		return new SearchResponse(pets, ownerMatches);
	}

	private static String clean(String value) {
		return value == null ? ANY : value.trim();
	}

	/** Lower-case "contains" pattern with LIKE wildcards in the input escaped. Empty input stays empty. */
	private static String like(String term) {
		if (term.isEmpty()) {
			return ANY;
		}
		String escaped = term.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
		return "%" + escaped + "%";
	}
}
