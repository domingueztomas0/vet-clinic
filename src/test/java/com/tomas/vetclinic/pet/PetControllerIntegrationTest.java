package com.tomas.vetclinic.pet;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.tomas.vetclinic.support.IntegrationTest;
import com.tomas.vetclinic.support.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.ObjectMapper;

@IntegrationTest
class PetControllerIntegrationTest {

	private static final AtomicLong PHONE_SEQUENCE = new AtomicLong(700_000_000L);
	private static final AtomicLong CHIP_SEQUENCE = new AtomicLong(1_000_000L);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void adminCreatesAndReadsPet() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);
		String chip = uniqueChip();

		String body = createPet(admin, ownerId, "Rex", chip).andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Rex"))
				.andExpect(jsonPath("$.species").value("DOG"))
				.andExpect(jsonPath("$.sex").value("MALE"))
				.andExpect(jsonPath("$.ownerId").value(ownerId))
				.andExpect(jsonPath("$.chipNumber").value(chip))
				.andReturn().getResponse().getContentAsString();
		long id = objectMapper.readTree(body).get("id").asLong();

		mockMvc.perform(get("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.weight").value(12.5))
				.andExpect(jsonPath("$.dateOfBirth").value("2020-01-15"));
	}

	@Test
	void returns400WithFieldDetailForBlankName() throws Exception {
		String admin = testUsers.adminBearer();
		createPet(admin, createOwner(admin), "  ", null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("name")));
	}

	@Test
	void returns400ForInvalidSpeciesFutureBirthDateAndNonPositiveWeight() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);

		Map<String, Object> bad = petBody("Rex", null);
		bad.put("species", "DRAGON");
		postPet(admin, ownerId, bad).andExpect(status().isBadRequest());

		bad = petBody("Rex", null);
		bad.put("dateOfBirth", LocalDate.now().plusDays(2).toString());
		postPet(admin, ownerId, bad).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("dateOfBirth")));

		bad = petBody("Rex", null);
		bad.put("weight", 0);
		postPet(admin, ownerId, bad).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("weight")));

		bad = petBody("Rex", null);
		bad.remove("species");
		postPet(admin, ownerId, bad).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field", hasItem("species")));
	}

	@Test
	void returns409WithClearMessageForDuplicateChipNumber() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);
		String chip = uniqueChip();
		createPet(admin, ownerId, "First", chip).andExpect(status().isCreated());

		createPet(admin, ownerId, "Second", chip)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message", containsString("already registered")));
	}

	@Test
	void acceptsTwoPetsWithoutChipNumber() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);

		createPet(admin, ownerId, "A", null).andExpect(status().isCreated());
		createPet(admin, ownerId, "B", null).andExpect(status().isCreated());
		createPet(admin, ownerId, "C", "  ").andExpect(status().isCreated());
	}

	@Test
	void returns404WhenCreatingPetForMissingOrDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();
		createPet(admin, 999_999L, "Ghost", null).andExpect(status().isNotFound());

		long ownerId = createOwner(admin);
		mockMvc.perform(delete("/api/owners/" + ownerId).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());
		createPet(admin, ownerId, "Ghost", null).andExpect(status().isNotFound());
	}

	@Test
	void updateChangesFieldsAndAllowsKeepingOwnChip() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);
		String chip = uniqueChip();
		long id = createPetId(admin, ownerId, "Old", chip);

		Map<String, Object> changed = petBody("New", chip);
		changed.put("species", "CAT");
		mockMvc.perform(put("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(changed)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("New"))
				.andExpect(jsonPath("$.species").value("CAT"))
				.andExpect(jsonPath("$.ownerId").value(ownerId));
	}

	@Test
	void returns409WhenUpdatingToChipOfAnotherPet() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);
		String taken = uniqueChip();
		createPetId(admin, ownerId, "Holder", taken);
		long id = createPetId(admin, ownerId, "Other", null);

		mockMvc.perform(put("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(petBody("Other", taken))))
				.andExpect(status().isConflict());
	}

	@Test
	void deletedPetIsAbsentFromListAndGetByIdReturns404() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);
		long kept = createPetId(admin, ownerId, "Kept", null);
		long removed = createPetId(admin, ownerId, "Removed", null);

		mockMvc.perform(delete("/api/pets/" + removed).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/pets").param("size", "1000").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) kept)))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) removed))));
		mockMvc.perform(get("/api/owners/" + ownerId + "/pets").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) removed))));
		mockMvc.perform(get("/api/pets/" + removed).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/pets/" + removed).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void listFiltersByOwnerId() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerA = createOwner(admin);
		long ownerB = createOwner(admin);
		long petA = createPetId(admin, ownerA, "OfA", null);
		long petB = createPetId(admin, ownerB, "OfB", null);

		mockMvc.perform(get("/api/pets").param("ownerId", String.valueOf(ownerA))
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) petA)))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) petB))));
		mockMvc.perform(get("/api/owners/" + ownerB + "/pets").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", hasItem((int) petB)))
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) petA))));
	}

	@Test
	void petsOfSoftDeletedOwnerAreNotReturnedByListings() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin);
		long petId = createPetId(admin, ownerId, "Orphan", null);

		mockMvc.perform(delete("/api/owners/" + ownerId).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/pets").param("size", "1000").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].id", not(hasItem((int) petId))));
		mockMvc.perform(get("/api/pets").param("ownerId", String.valueOf(ownerId))
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));
		mockMvc.perform(get("/api/owners/" + ownerId + "/pets").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
	}

	@Test
	void vetCanReadButGets403OnWrites() throws Exception {
		String admin = testUsers.adminBearer();
		String vet = testUsers.vetBearer();
		long ownerId = createOwner(admin);
		long id = createPetId(admin, ownerId, "Readable", null);

		mockMvc.perform(get("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/pets").header(HttpHeaders.AUTHORIZATION, vet)).andExpect(status().isOk());
		mockMvc.perform(get("/api/owners/" + ownerId + "/pets").header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		createPet(vet, ownerId, "Blocked", null)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
		mockMvc.perform(put("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, vet)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(petBody("Blocked", null))))
				.andExpect(status().isForbidden());
		mockMvc.perform(delete("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());
	}

	@Test
	void returns401OnEveryPetEndpointWithoutToken() throws Exception {
		mockMvc.perform(get("/api/pets")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/pets/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/owners/1/pets")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/owners/1/pets").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/pets/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/pets/1")).andExpect(status().isUnauthorized());
	}

	private long createOwner(String admin) throws Exception {
		Map<String, Object> owner = new HashMap<>();
		owner.put("fullName", "Pet Owner");
		owner.put("phone", "+" + PHONE_SEQUENCE.incrementAndGet());
		String body = mockMvc.perform(post("/api/owners").header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(owner)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private long createPetId(String bearer, long ownerId, String name, String chip) throws Exception {
		String body = createPet(bearer, ownerId, name, chip).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private ResultActions createPet(String bearer, long ownerId, String name, String chip) throws Exception {
		return postPet(bearer, ownerId, petBody(name, chip));
	}

	private ResultActions postPet(String bearer, long ownerId, Map<String, Object> body) throws Exception {
		return mockMvc.perform(post("/api/owners/" + ownerId + "/pets").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
	}

	private Map<String, Object> petBody(String name, String chip) {
		Map<String, Object> map = new HashMap<>();
		map.put("name", name);
		map.put("species", "DOG");
		map.put("breed", "Labrador");
		map.put("sex", "MALE");
		map.put("dateOfBirth", "2020-01-15");
		map.put("weight", 12.5);
		map.put("color", "Brown");
		map.put("chipNumber", chip);
		return map;
	}

	private String uniqueChip() {
		return "CHIP" + CHIP_SEQUENCE.incrementAndGet();
	}
}
