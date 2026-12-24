package com.tomas.vetclinic.owner;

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

import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class OwnerControllerTest {

	private static final String BASE = "/api/owners";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private OwnerRepository ownerRepository;

	static String uniquePhone() {
		return "+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L);
	}

	private static String json(String fullName, String phone, String email) {
		return "{\"fullName\":" + quote(fullName) + ",\"phone\":" + quote(phone) + ",\"email\":" + quote(email) + "}";
	}

	private static String quote(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private ResultActions create(String bearer, String body) throws Exception {
		return mockMvc.perform(post(BASE).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions update(String bearer, Long id, String body) throws Exception {
		return mockMvc.perform(put(BASE + "/" + id).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private Owner saveOwner() {
		return ownerRepository.save(new Owner("Saved Owner", uniquePhone(), null));
	}

	@Test
	void adminCreatesOwnerAndReadsItBack() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = uniquePhone();

		create(admin, json("Ana Lopez", phone, "ana@example.com"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.fullName").value("Ana Lopez"))
				.andExpect(jsonPath("$.phone").value(phone))
				.andExpect(jsonPath("$.email").value("ana@example.com"))
				.andExpect(jsonPath("$.deleted").value(false))
				.andExpect(jsonPath("$.createdAt").isString());

		Long id = ownerRepository.findAll().stream().filter(o -> o.getPhone().equals(phone)).findFirst()
				.orElseThrow().getId();
		mockMvc.perform(get(BASE + "/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Ana Lopez"));
	}

	@Test
	void createAcceptsMissingEmail() throws Exception {
		create(testUsers.adminBearer(), json("No Email", uniquePhone(), null))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").doesNotExist());
	}

	@Test
	void returns400WhenFullNameIsBlank() throws Exception {
		create(testUsers.adminBearer(), json("   ", uniquePhone(), null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.details[?(@.field == 'fullName')]").isNotEmpty());
	}

	@Test
	void returns400WhenPhoneIsBlankOrMalformedOrEmailInvalid() throws Exception {
		String admin = testUsers.adminBearer();

		create(admin, json("Blank Phone", "", null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("phone")));
		create(admin, json("Bad Phone", "call-me-maybe", null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("phone")));
		create(admin, json("Bad Email", uniquePhone(), "not-an-email"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("email")));
	}

	@Test
	void returns409NamingThePhoneWhenPhoneAlreadyExists() throws Exception {
		String admin = testUsers.adminBearer();
		String phone = uniquePhone();
		create(admin, json("First", phone, null)).andExpect(status().isCreated());

		create(admin, json("Second", phone, null))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString(phone)));
	}

	@Test
	void returns409WhenPhoneBelongsToSoftDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		mockMvc.perform(delete(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk());

		create(admin, json("Reuse", owner.getPhone(), null))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(owner.getPhone())));
	}

	@Test
	void returns404WhenOwnerDoesNotExist() throws Exception {
		mockMvc.perform(get(BASE + "/999999999").header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void deleteReturns200WithDeletedOwnerAndHidesItFromGetAndList() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();

		mockMvc.perform(delete(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(owner.getId()))
				.andExpect(jsonPath("$.deleted").value(true))
				.andExpect(jsonPath("$.deletedAt").isString());

		mockMvc.perform(get(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(get(BASE).param("size", "100").param("sort", "id,desc")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + owner.getId() + ")]").isEmpty());

		assertThat(ownerRepository.findById(owner.getId())).isPresent();
	}

	@Test
	void returns404WhenDeletingOrUpdatingAnAlreadyDeletedOwner() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();
		mockMvc.perform(delete(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk());

		mockMvc.perform(delete(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		update(admin, owner.getId(), json("Back", uniquePhone(), null)).andExpect(status().isNotFound());
	}

	@Test
	void listUsesStablePageJsonShapeWithoutSpringDataWarning(CapturedOutput output) throws Exception {
		String admin = testUsers.adminBearer();
		saveOwner();

		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isArray())
				.andExpect(jsonPath("$.content.length()").isNumber())
				.andExpect(jsonPath("$.page.size").value(20))
				.andExpect(jsonPath("$.page.number").value(0))
				.andExpect(jsonPath("$.page.totalElements").isNumber())
				.andExpect(jsonPath("$.page.totalPages").isNumber())
				.andExpect(jsonPath("$.totalElements").doesNotExist());

		assertThat(output.getAll()).doesNotContain("PageImpl");
	}

	@Test
	void listPaginatesWithRequestedSize() throws Exception {
		String admin = testUsers.adminBearer();
		saveOwner();
		saveOwner();

		mockMvc.perform(get(BASE).param("size", "1").param("page", "1").header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.page.size").value(1))
				.andExpect(jsonPath("$.page.number").value(1));
	}

	@Test
	void vetCanReadButGets403OnPostPutAndDelete() throws Exception {
		String vet = testUsers.vetBearer();
		Owner owner = saveOwner();

		mockMvc.perform(get(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(owner.getId()));
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, vet)).andExpect(status().isOk());

		create(vet, json("Nope", uniquePhone(), null)).andExpect(status().isForbidden());
		update(vet, owner.getId(), json("Nope", uniquePhone(), null)).andExpect(status().isForbidden());
		mockMvc.perform(delete(BASE + "/" + owner.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());

		assertThat(ownerRepository.findById(owner.getId()).orElseThrow().isDeleted()).isFalse();
	}

	@Test
	void returns401OnEveryOwnerEndpointWithoutToken() throws Exception {
		String body = json("X Y", uniquePhone(), null);

		mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		mockMvc.perform(put(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(BASE + "/1")).andExpect(status().isUnauthorized());
	}

	@Test
	void updateChangesFieldsAndAllowsKeepingOwnPhone() throws Exception {
		String admin = testUsers.adminBearer();
		Owner owner = saveOwner();

		update(admin, owner.getId(), json("Renamed", owner.getPhone(), "new@example.com"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Renamed"))
				.andExpect(jsonPath("$.phone").value(owner.getPhone()))
				.andExpect(jsonPath("$.email").value("new@example.com"));

		String newPhone = uniquePhone();
		update(admin, owner.getId(), json("Renamed", newPhone, null))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.phone").value(newPhone))
				.andExpect(jsonPath("$.email").doesNotExist());
	}

	@Test
	void updateReturns409WhenPhoneBelongsToAnotherOwner() throws Exception {
		String admin = testUsers.adminBearer();
		Owner first = saveOwner();
		Owner second = saveOwner();

		update(admin, first.getId(), json("Taken", second.getPhone(), null))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(second.getPhone())));
	}

	@Test
	void updateReturns404ForUnknownOwnerAnd400ForBlankFullName() throws Exception {
		String admin = testUsers.adminBearer();

		update(admin, 999999999L, json("Ghost", uniquePhone(), null)).andExpect(status().isNotFound());

		Owner owner = saveOwner();
		update(admin, owner.getId(), json("", owner.getPhone(), null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[?(@.field == 'fullName')]").isNotEmpty());
	}
}
