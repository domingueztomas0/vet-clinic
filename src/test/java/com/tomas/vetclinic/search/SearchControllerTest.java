package com.tomas.vetclinic.search;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.pet.Pet;
import com.tomas.vetclinic.pet.PetRepository;
import com.tomas.vetclinic.pet.Species;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class SearchControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	private static String token() {
		return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
	}

	private static String uniquePhone() {
		return "+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L);
	}

	private Owner saveOwner(String name) {
		return ownerRepository.save(new Owner(name, uniquePhone(), null));
	}

	private Pet savePet(Owner owner, String name, String chip) {
		Pet pet = new Pet(owner, name, Species.DOG);
		pet.setChipNumber(chip);
		return petRepository.save(pet);
	}

	private ResultActions search(String bearer, String... params) throws Exception {
		var request = get("/api/search").header(HttpHeaders.AUTHORIZATION, bearer);
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request);
	}

	@Test
	void exactPhoneReturnsTheOwnerAndTheirPets() throws Exception {
		String t = token();
		Owner owner = saveOwner("Phone Owner " + t);
		Pet first = savePet(owner, "Alpha" + t, null);
		Pet second = savePet(owner, "Beta" + t, null);

		search(testUsers.vetBearer(), "q", owner.getPhone())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owners[0].owner.phone").value(owner.getPhone()))
				.andExpect(jsonPath("$.owners[0].pets[*].id")
						.value(containsInAnyOrder(first.getId().intValue(), second.getId().intValue())))
				.andExpect(jsonPath("$.pets[*].pet.id")
						.value(containsInAnyOrder(first.getId().intValue(), second.getId().intValue())))
				.andExpect(jsonPath("$.pets[0].owner.id").value(owner.getId()));

		search(testUsers.adminBearer(), "phone", owner.getPhone())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.pets", hasSize(2)));
	}

	@Test
	void exactChipReturnsThatPetWithItsOwner() throws Exception {
		String t = token();
		Owner owner = saveOwner("Chip Owner " + t);
		Pet pet = savePet(owner, "Chipped" + t, "CHIP-" + t);
		savePet(owner, "Unchipped" + t, "CHIP-" + t + "X");

		search(testUsers.adminBearer(), "q", "CHIP-" + t)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pets", hasSize(1)))
				.andExpect(jsonPath("$.pets[0].pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.pets[0].pet.chipNumber").value("CHIP-" + t))
				.andExpect(jsonPath("$.pets[0].owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(owner.getId()));

		search(testUsers.adminBearer(), "chip", "CHIP-" + t)
				.andExpect(jsonPath("$.pets", hasSize(1)))
				.andExpect(jsonPath("$.pets[0].pet.id").value(pet.getId()));
	}

	@Test
	void partialChipDoesNotMatch() throws Exception {
		String t = token();
		savePet(saveOwner("Partial Chip " + t), "Pc" + t, "CHIP-" + t);

		search(testUsers.adminBearer(), "chip", "CHIP-" + t.substring(0, 6))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pets", hasSize(0)))
				.andExpect(jsonPath("$.owners", hasSize(0)));
	}

	@Test
	void partialCaseInsensitiveOwnerNameMatches() throws Exception {
		String t = token();
		Owner owner = saveOwner("Maria Gonzalez " + t);
		saveOwner("Someone Else");

		search(testUsers.adminBearer(), "ownerName", ("gonzALEZ " + t.substring(0, 6)).toUpperCase())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(owner.getId()));

		search(testUsers.adminBearer(), "q", "mARIA gonzalez " + t)
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(owner.getId()));
	}

	@Test
	void partialCaseInsensitivePetNameMatches() throws Exception {
		String t = token();
		Owner owner = saveOwner("Pet Name Owner " + t);
		Pet pet = savePet(owner, "Fluffy" + t, null);
		savePet(owner, "Rex" + t, null);

		search(testUsers.vetBearer(), "petName", "FLUFFY" + t.toUpperCase().substring(0, 5))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pets", hasSize(1)))
				.andExpect(jsonPath("$.pets[0].pet.id").value(pet.getId()))
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(owner.getId()))
				.andExpect(jsonPath("$.owners[0].pets", hasSize(2)));

		search(testUsers.vetBearer(), "q", "fluffy" + t)
				.andExpect(jsonPath("$.pets", hasSize(1)))
				.andExpect(jsonPath("$.pets[0].pet.id").value(pet.getId()));
	}

	@Test
	void combinedParametersNarrowTheResult() throws Exception {
		String t = token();
		Owner owner = saveOwner("Narrow Owner " + t);
		Pet rex = savePet(owner, "Rex" + t, null);
		savePet(owner, "Max" + t, null);

		search(testUsers.adminBearer(), "ownerName", "narrow owner " + t, "petName", "rex" + t)
				.andExpect(jsonPath("$.pets", hasSize(1)))
				.andExpect(jsonPath("$.pets[0].pet.id").value(rex.getId()));

		search(testUsers.adminBearer(), "ownerName", "narrow owner " + t, "petName", "nomatch" + t)
				.andExpect(jsonPath("$.pets", hasSize(0)))
				.andExpect(jsonPath("$.owners", hasSize(0)));
	}

	@Test
	void softDeletedOwnerAndTheirPetsNeverAppear() throws Exception {
		String t = token();
		Owner owner = saveOwner("Deleted Owner " + t);
		savePet(owner, "Orphan" + t, "CHIP-" + t);
		owner.markDeleted();
		ownerRepository.save(owner);

		for (String[] params : new String[][] { { "q", "Deleted Owner " + t }, { "q", owner.getPhone() },
				{ "q", "Orphan" + t }, { "q", "CHIP-" + t }, { "ownerName", t }, { "phone", owner.getPhone() },
				{ "petName", "Orphan" + t }, { "chip", "CHIP-" + t } }) {
			search(testUsers.adminBearer(), params)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.pets", hasSize(0)))
					.andExpect(jsonPath("$.owners", hasSize(0)));
		}
	}

	@Test
	void softDeletedPetNeverAppearsButOwnerAndOtherPetsDo() throws Exception {
		String t = token();
		Owner owner = saveOwner("Alive Owner " + t);
		Pet gone = savePet(owner, "Gone" + t, "CHIP-" + t);
		Pet kept = savePet(owner, "Kept" + t, null);
		gone.markDeleted();
		petRepository.save(gone);

		for (String[] params : new String[][] { { "q", "Gone" + t }, { "q", "CHIP-" + t }, { "petName", "Gone" + t },
				{ "chip", "CHIP-" + t } }) {
			search(testUsers.adminBearer(), params)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.pets", hasSize(0)))
					.andExpect(jsonPath("$.owners", hasSize(0)));
		}

		search(testUsers.adminBearer(), "q", owner.getPhone())
				.andExpect(jsonPath("$.pets", hasSize(1)))
				.andExpect(jsonPath("$.pets[0].pet.id").value(kept.getId()))
				.andExpect(jsonPath("$.owners[0].pets", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].pets[0].id").value(kept.getId()));
	}

	@Test
	void likeWildcardsInTheQueryAreTreatedAsLiterals() throws Exception {
		String t = token();
		Owner owner = saveOwner("Wildcard Owner " + t);
		Owner literal = saveOwner("Literal%Owner_" + t);

		// Only the uniquely named records of this test are asserted: other tests' rows are never relied on.
		search(testUsers.adminBearer(), "q", "%" + t)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners[?(@.owner.id == " + owner.getId() + ")]").isEmpty());
		search(testUsers.adminBearer(), "q", "Wildcard_Owner " + t)
				.andExpect(jsonPath("$.owners[?(@.owner.id == " + owner.getId() + ")]").isEmpty());
		search(testUsers.adminBearer(), "q", "Wildcard Owner " + t)
				.andExpect(jsonPath("$.owners[?(@.owner.id == " + owner.getId() + ")]").isNotEmpty());

		// A literal percent sign and underscore in a stored name match only themselves.
		search(testUsers.adminBearer(), "q", "Literal%Owner_" + t)
				.andExpect(jsonPath("$.owners", hasSize(1)))
				.andExpect(jsonPath("$.owners[0].owner.id").value(literal.getId()));
		search(testUsers.adminBearer(), "q", "Literal_Owner%" + t)
				.andExpect(jsonPath("$.owners[?(@.owner.id == " + literal.getId() + ")]").isEmpty());

		// A lone wildcard is accepted; what it returns depends on the rest of the shared database, so it is not asserted.
		search(testUsers.adminBearer(), "q", "%").andExpect(status().isOk());
		search(testUsers.adminBearer(), "q", "_").andExpect(status().isOk());
	}

	@Test
	void returns401WithoutToken() throws Exception {
		mockMvc.perform(get("/api/search").param("q", "anything"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401));
	}

	@Test
	void returns400WhenNoQueryIsGiven() throws Exception {
		search(testUsers.adminBearer())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.path").value("/api/search"));
	}

	@Test
	void returns400WhenAllParametersAreBlank() throws Exception {
		search(testUsers.vetBearer(), "q", "   ", "ownerName", "", "phone", " ", "petName", "", "chip", " ")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
	}
}
