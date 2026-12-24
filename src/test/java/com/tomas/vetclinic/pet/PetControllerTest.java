package com.tomas.vetclinic.pet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.ThreadLocalRandom;

import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class PetControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private PetRepository petRepository;

	static String uniqueChip() {
		return "CHIP-" + ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
	}

	private static String uniquePhone() {
		return "+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L);
	}

	private static String json(String name, String chip) {
		return "{\"name\":" + quote(name) + ",\"species\":\"DOG\",\"breed\":\"Beagle\",\"sex\":\"MALE\","
				+ "\"dateOfBirth\":\"2020-05-01\",\"weight\":12.5,\"color\":\"brown\",\"chipNumber\":" + quote(chip) + "}";
	}

	private static String quote(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private Owner saveOwner() {
		return ownerRepository.save(new Owner("Pet Owner", uniquePhone(), null));
	}

	private Pet savePet(Owner owner) {
		return petRepository.save(new Pet(owner, "Saved Pet", Species.CAT));
	}

	private ResultActions create(String bearer, Long ownerId, String body) throws Exception {
		return mockMvc.perform(post("/api/owners/" + ownerId + "/pets").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions update(String bearer, Long id, String body) throws Exception {
		return mockMvc.perform(put("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions deletePet(String bearer, Long id) throws Exception {
		return mockMvc.perform(delete("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, bearer));
	}

	private ResultActions list(String bearer, String url) throws Exception {
		return mockMvc.perform(get(url).param("size", "100").header(HttpHeaders.AUTHORIZATION, bearer));
	}

	@Test
	void adminCreatesPetForOwnerAndReadsItBack() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		String chip = uniqueChip();

		create(admin, owner.getId(), json("Rex", chip))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.name").value("Rex"))
				.andExpect(jsonPath("$.species").value("DOG"))
				.andExpect(jsonPath("$.breed").value("Beagle"))
				.andExpect(jsonPath("$.sex").value("MALE"))
				.andExpect(jsonPath("$.dateOfBirth").value("2020-05-01"))
				.andExpect(jsonPath("$.weight").value(12.5))
				.andExpect(jsonPath("$.color").value("brown"))
				.andExpect(jsonPath("$.chipNumber").value(chip))
				.andExpect(jsonPath("$.ownerId").value(owner.getId()))
				.andExpect(jsonPath("$.deleted").value(false));

		Long id = petRepository.findAll().stream().filter(p -> chip.equals(p.getChipNumber())).findFirst()
				.orElseThrow().getId();
		mockMvc.perform(get("/api/pets/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Rex"));
	}

	@Test
	void returns400WhenNameIsBlank() throws Exception {
		Owner owner = saveOwner();

		create(testUsers.adminBearer(), owner.getId(), json("   ", null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.details[?(@.field == 'name')]").isNotEmpty());
	}

	@Test
	void returns400ForMissingSpeciesFutureBirthDateNonPositiveWeightAndUnknownSex() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();

		create(admin, owner.getId(), "{\"name\":\"NoSpecies\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("species")));
		create(admin, owner.getId(), "{\"name\":\"Future\",\"species\":\"CAT\",\"dateOfBirth\":\"2999-01-01\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("dateOfBirth")));
		create(admin, owner.getId(), "{\"name\":\"Light\",\"species\":\"CAT\",\"weight\":0}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("weight")));
		create(admin, owner.getId(), "{\"name\":\"Odd\",\"species\":\"CAT\",\"sex\":\"ROBOT\"}")
				.andExpect(status().isBadRequest());
	}

	@Test
	void createDefaultsSexToUnknownWhenMissing() throws Exception {
		Owner owner = saveOwner();

		create(testUsers.adminBearer(), owner.getId(), "{\"name\":\"Minimal\",\"species\":\"OTHER\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.sex").value("UNKNOWN"))
				.andExpect(jsonPath("$.chipNumber").doesNotExist());
	}

	@Test
	void returns409NamingTheChipWhenChipNumberAlreadyExists() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		String chip = uniqueChip();
		create(admin, owner.getId(), json("First", chip)).andExpect(status().isCreated());

		create(admin, owner.getId(), json("Second", chip))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString(chip)));
	}

	@Test
	void returns409WhenChipBelongsToSoftDeletedPet() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		String chip = uniqueChip();
		create(admin, owner.getId(), json("Gone", chip)).andExpect(status().isCreated());
		Pet pet = petRepository.findAll().stream().filter(p -> chip.equals(p.getChipNumber())).findFirst()
				.orElseThrow();
		deletePet(admin, pet.getId()).andExpect(status().isOk());

		create(admin, owner.getId(), json("Reuse", chip))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(chip)));
	}

	@Test
	void acceptsTwoPetsWithNullChipNumber() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();

		create(admin, owner.getId(), json("NoChipOne", null)).andExpect(status().isCreated());
		create(admin, owner.getId(), json("NoChipTwo", null)).andExpect(status().isCreated());
		create(admin, owner.getId(), json("BlankChip", "  ")).andExpect(status().isCreated());
	}

	@Test
	void returns404WhenCreatingPetForMissingOrSoftDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();

		create(admin, 999999999L, json("Ghost", null)).andExpect(status().isNotFound());

		Owner owner = saveOwner();
		owner.markDeleted();
		ownerRepository.save(owner);
		create(admin, owner.getId(), json("Orphan", null))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void deleteReturns200WithPetBodyAndHidesItFromGetAndList() throws Exception {
		String admin = testUsers.adminBearer();
		Pet pet = savePet(saveOwner());

		deletePet(admin, pet.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(pet.getId()))
				.andExpect(jsonPath("$.deleted").value(true))
				.andExpect(jsonPath("$.deletedAt").isString());

		mockMvc.perform(get("/api/pets/" + pet.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		list(admin, "/api/pets?sort=id,desc")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + pet.getId() + ")]").isEmpty());
		assertThat(petRepository.findById(pet.getId())).isPresent();
	}

	@Test
	void returns404WhenDeletingOrUpdatingAnAlreadyDeletedPet() throws Exception {
		String admin = testUsers.adminBearer();
		Pet pet = savePet(saveOwner());
		deletePet(admin, pet.getId()).andExpect(status().isOk());

		deletePet(admin, pet.getId()).andExpect(status().isNotFound());
		update(admin, pet.getId(), json("Back", null)).andExpect(status().isNotFound());
	}

	@Test
	void listHidesPetsOfSoftDeletedOwnerWithoutFlaggingThePets() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		Pet pet = savePet(owner);
		Owner other = saveOwner();
		Pet otherPet = savePet(other);
		list(admin, "/api/pets?sort=id,desc")
				.andExpect(jsonPath("$.content[?(@.id == " + pet.getId() + ")]").isNotEmpty());

		owner.markDeleted();
		ownerRepository.save(owner);

		list(admin, "/api/pets?sort=id,desc")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + pet.getId() + ")]").isEmpty())
				.andExpect(jsonPath("$.content[?(@.id == " + otherPet.getId() + ")]").isNotEmpty());
		list(admin, "/api/pets?ownerId=" + owner.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));
		assertThat(petRepository.findById(pet.getId()).orElseThrow().isDeleted()).isFalse();
	}

	@Test
	void listFiltersByOwnerIdAndUsesStablePageShape() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		Pet first = savePet(owner);
		Pet second = savePet(owner);
		savePet(saveOwner());

		list(admin, "/api/pets?ownerId=" + owner.getId())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[0].id").value(first.getId()))
				.andExpect(jsonPath("$.content[1].id").value(second.getId()))
				.andExpect(jsonPath("$.page.totalElements").value(2))
				.andExpect(jsonPath("$.page.number").value(0));
		mockMvc.perform(get("/api/pets").param("size", "1").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.page.size").value(1));
	}

	@Test
	void listByOwnerEndpointReturnsOnlyActivePetsOfThatOwner() throws Exception {
		String vet = testUsers.vetBearer();
		Owner owner = saveOwner();
		Pet active = savePet(owner);
		Pet removed = savePet(owner);
		removed.markDeleted();
		petRepository.save(removed);
		savePet(saveOwner());

		list(vet, "/api/owners/" + owner.getId() + "/pets")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(active.getId()));
	}

	@Test
	void listByOwnerEndpointReturns404ForMissingOrSoftDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();
		list(admin, "/api/owners/999999999/pets").andExpect(status().isNotFound());

		Owner owner = saveOwner();
		owner.markDeleted();
		ownerRepository.save(owner);
		list(admin, "/api/owners/" + owner.getId() + "/pets").andExpect(status().isNotFound());
	}

	@Test
	void updateChangesFieldsAndAllowsKeepingOwnChip() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		String chip = uniqueChip();
		create(admin, owner.getId(), json("Old", chip)).andExpect(status().isCreated());
		Pet pet = petRepository.findAll().stream().filter(p -> chip.equals(p.getChipNumber())).findFirst()
				.orElseThrow();

		update(admin, pet.getId(), json("Renamed", chip))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Renamed"))
				.andExpect(jsonPath("$.chipNumber").value(chip))
				.andExpect(jsonPath("$.ownerId").value(owner.getId()));

		update(admin, pet.getId(), json("Renamed", null))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.chipNumber").doesNotExist());
	}

	@Test
	void updateReturns409WhenChipBelongsToAnotherPetAnd400ForBlankName() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		String chip = uniqueChip();
		create(admin, owner.getId(), json("Holder", chip)).andExpect(status().isCreated());
		Pet other = savePet(owner);

		update(admin, other.getId(), json("Taker", chip))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(chip)));
		update(admin, other.getId(), json("", null)).andExpect(status().isBadRequest());
		update(admin, 999999999L, json("Ghost", null)).andExpect(status().isNotFound());
	}

	@Test
	void vetCanReadButGets403OnPostPutAndDelete() throws Exception {
		String vet = testUsers.vetBearer();
		Owner owner = saveOwner();
		Pet pet = savePet(owner);

		mockMvc.perform(get("/api/pets/" + pet.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk());
		list(vet, "/api/pets").andExpect(status().isOk());

		create(vet, owner.getId(), json("Nope", null)).andExpect(status().isForbidden());
		update(vet, pet.getId(), json("Nope", null)).andExpect(status().isForbidden());
		deletePet(vet, pet.getId()).andExpect(status().isForbidden());

		assertThat(petRepository.findById(pet.getId()).orElseThrow().isDeleted()).isFalse();
	}

	@Test
	void returns401OnEveryPetEndpointWithoutToken() throws Exception {
		String body = json("X Y", null);

		mockMvc.perform(post("/api/owners/1/pets").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/owners/1/pets")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/pets/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/pets")).andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/pets/1").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/pets/1")).andExpect(status().isUnauthorized());
	}
}
