package com.tomas.vetclinic.search;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class SearchControllerIntegrationTest {

	private static final AtomicLong SEQUENCE = new AtomicLong(800_000_000L);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void searchByExactPhoneReturnsOwnerAndTheirPets() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = nextPhone();
		long ownerId = createOwner(admin, "Phone Owner", phone);
		long petId = createPet(admin, ownerId, "Rocky", nextChip());

		search(admin, "phone", phone)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners.length()").value(1))
				.andExpect(jsonPath("$.owners[0].id").value(ownerId))
				.andExpect(jsonPath("$.owners[0].pets[0].id").value(petId))
				.andExpect(jsonPath("$.pets[0].id").value(petId))
				.andExpect(jsonPath("$.pets[0].owner.id").value(ownerId))
				.andExpect(jsonPath("$.pets[0].owner.phone").value(phone));
		search(admin, "q", phone)
				.andExpect(jsonPath("$.owners[0].id").value(ownerId))
				.andExpect(jsonPath("$.pets[0].id").value(petId));
	}

	@Test
	void searchByExactChipReturnsThatPet() throws Exception {
		String admin = testUsers.adminBearer();
		long ownerId = createOwner(admin, "Chip Owner", nextPhone());
		String chip = nextChip();
		long petId = createPet(admin, ownerId, "Chipped", chip);
		createPet(admin, ownerId, "Other", nextChip());

		search(admin, "chip", chip)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pets.length()").value(1))
				.andExpect(jsonPath("$.pets[0].id").value(petId))
				.andExpect(jsonPath("$.pets[0].chipNumber").value(chip))
				.andExpect(jsonPath("$.owners[0].id").value(ownerId));
		search(admin, "q", chip)
				.andExpect(jsonPath("$.pets.length()").value(1))
				.andExpect(jsonPath("$.pets[0].id").value(petId));
		search(admin, "chip", chip.substring(0, chip.length() - 1))
				.andExpect(jsonPath("$.pets.length()").value(0))
				.andExpect(jsonPath("$.owners.length()").value(0));
	}

	@Test
	void searchByPartialCaseInsensitiveOwnerNameAndPetName() throws Exception {
		String admin = testUsers.adminBearer();
		String token = "Zq" + SEQUENCE.incrementAndGet();
		long ownerId = createOwner(admin, "Maria " + token + " Lopez", nextPhone());
		long petId = createPet(admin, ownerId, "Fluffy" + token, null);

		search(admin, "ownerName", token.toUpperCase())
				.andExpect(jsonPath("$.owners.length()").value(1))
				.andExpect(jsonPath("$.owners[0].id").value(ownerId));
		search(admin, "petName", "fLUFFY" + token.toLowerCase().substring(0, 4))
				.andExpect(jsonPath("$.pets.length()").value(1))
				.andExpect(jsonPath("$.pets[0].id").value(petId))
				.andExpect(jsonPath("$.owners[0].id").value(ownerId));
		search(admin, "q", token.toLowerCase())
				.andExpect(jsonPath("$.owners[*].id", hasItem((int) ownerId)))
				.andExpect(jsonPath("$.pets[*].id", hasItem((int) petId)));
	}

	@Test
	void specificParametersNarrowTheResult() throws Exception {
		String admin = testUsers.adminBearer();
		String token = "Nr" + SEQUENCE.incrementAndGet();
		long first = createOwner(admin, token + " Alpha", nextPhone());
		long second = createOwner(admin, token + " Beta", nextPhone());
		createPet(admin, first, "Same" + token, null);
		createPet(admin, second, "Same" + token, null);

		mockMvc.perform(get("/api/search").param("q", token).param("ownerName", "beta")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners.length()").value(1))
				.andExpect(jsonPath("$.owners[0].id").value(second))
				.andExpect(jsonPath("$.pets.length()").value(1))
				.andExpect(jsonPath("$.pets[0].owner.id").value(second));
	}

	@Test
	void softDeletedOwnerAndPetNeverAppear() throws Exception {
		String admin = testUsers.adminBearer();
		String token = "Gone" + SEQUENCE.incrementAndGet();

		String deletedOwnerPhone = nextPhone();
		long deletedOwner = createOwner(admin, token + " Owner", deletedOwnerPhone);
		String ownerPetChip = nextChip();
		createPet(admin, deletedOwner, token + "Pet", ownerPetChip);
		mockMvc.perform(delete("/api/owners/" + deletedOwner).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		long liveOwner = createOwner(admin, token + " Live", nextPhone());
		String deletedPetChip = nextChip();
		long deletedPet = createPet(admin, liveOwner, token + "Removed", deletedPetChip);
		long livePet = createPet(admin, liveOwner, token + "Kept", null);
		mockMvc.perform(delete("/api/pets/" + deletedPet).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		search(admin, "q", token)
				.andExpect(jsonPath("$.owners[*].id", not(hasItem((int) deletedOwner))))
				.andExpect(jsonPath("$.owners[*].id", hasItem((int) liveOwner)))
				.andExpect(jsonPath("$.owners[0].pets[*].id", not(hasItem((int) deletedPet))))
				.andExpect(jsonPath("$.owners[0].pets[*].id", hasItem((int) livePet)))
				.andExpect(jsonPath("$.pets[*].id", not(hasItem((int) deletedPet))))
				.andExpect(jsonPath("$.pets[*].id", hasItem((int) livePet)));
		search(admin, "phone", deletedOwnerPhone)
				.andExpect(jsonPath("$.owners.length()").value(0))
				.andExpect(jsonPath("$.pets.length()").value(0));
		search(admin, "chip", ownerPetChip).andExpect(jsonPath("$.pets.length()").value(0))
				.andExpect(jsonPath("$.owners.length()").value(0));
		search(admin, "chip", deletedPetChip).andExpect(jsonPath("$.pets.length()").value(0))
				.andExpect(jsonPath("$.owners.length()").value(0));
		search(admin, "petName", token + "Removed").andExpect(jsonPath("$.pets.length()").value(0))
				.andExpect(jsonPath("$.owners.length()").value(0));
	}

	@Test
	void vetCanSearch() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = nextPhone();
		long ownerId = createOwner(admin, "Vet Visible", phone);

		search(testUsers.vetBearer(), "phone", phone)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.owners[0].id").value(ownerId));
	}

	@Test
	void returns401WithoutToken() throws Exception {
		mockMvc.perform(get("/api/search").param("q", "x"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401));
	}

	@Test
	void returns400WhenNoQueryIsGiven() throws Exception {
		String admin = testUsers.adminBearer();
		mockMvc.perform(get("/api/search").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400));
		mockMvc.perform(get("/api/search").param("q", "   ").param("chip", " ")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isBadRequest());
	}

	@Test
	void likeWildcardsInTheQueryAreTakenLiterally() throws Exception {
		String admin = testUsers.adminBearer();
		createOwner(admin, "Wildcard Owner", nextPhone());

		search(admin, "q", "%").andExpect(status().isOk())
				.andExpect(jsonPath("$.owners.length()").value(0))
				.andExpect(jsonPath("$.pets.length()").value(0));
	}

	private ResultActions search(String bearer, String param, String value) throws Exception {
		return mockMvc.perform(get("/api/search").param(param, value).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private long createOwner(String admin, String fullName, String phone) throws Exception {
		Map<String, Object> owner = new HashMap<>();
		owner.put("fullName", fullName);
		owner.put("phone", phone);
		String body = mockMvc.perform(post("/api/owners").header(HttpHeaders.AUTHORIZATION, admin)
				.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(owner)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private long createPet(String admin, long ownerId, String name, String chip) throws Exception {
		Map<String, Object> pet = new HashMap<>();
		pet.put("name", name);
		pet.put("species", "DOG");
		pet.put("chipNumber", chip);
		String body = mockMvc.perform(post("/api/owners/" + ownerId + "/pets")
				.header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(pet)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(body).get("id").asLong();
	}

	private String nextPhone() {
		return "+" + SEQUENCE.incrementAndGet();
	}

	private String nextChip() {
		return "SRCH" + SEQUENCE.incrementAndGet();
	}
}
