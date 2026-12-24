package com.tomas.vetclinic.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class ServiceItemControllerTest {

	private static final String BASE = "/api/services";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	@Autowired
	private ServiceItemRepository serviceItemRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private static String uniqueCode() {
		return "SVC-" + UUID.randomUUID().toString().substring(0, 8);
	}

	private static String json(String code, String name, Object duration, Object price) {
		return "{\"code\":" + quote(code) + ",\"name\":" + quote(name) + ",\"durationMinutes\":" + duration
				+ ",\"price\":" + price + "}";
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

	private ServiceItem saveItem(String name) {
		return serviceItemRepository.save(new ServiceItem(uniqueCode(), name, 30, new BigDecimal("25.00")));
	}

	@Test
	void adminCreatesServiceAndReadsItBack() throws Exception {
		String admin = testUsers.adminBearer();
		String code = uniqueCode();

		create(admin, json(code, "Vaccination", 20, "35.50"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.code").value(code))
				.andExpect(jsonPath("$.name").value("Vaccination"))
				.andExpect(jsonPath("$.durationMinutes").value(20))
				.andExpect(jsonPath("$.price").value(35.5))
				.andExpect(jsonPath("$.createdAt").isString());

		Long id = serviceItemRepository.findAll().stream().filter(s -> s.getCode().equals(code)).findFirst()
				.orElseThrow().getId();
		assertThat(serviceItemRepository.findById(id).orElseThrow().getPrice()).isEqualByComparingTo("35.50");
		mockMvc.perform(get(BASE + "/" + id).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value(code));
	}

	@Test
	void createAcceptsZeroPrice() throws Exception {
		create(testUsers.adminBearer(), json(uniqueCode(), "Free checkup", 10, "0"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.price").value(0));
	}

	@Test
	void returns400WhenNameIsBlankOrPriceNegativeOrDurationBelowOne() throws Exception {
		String admin = testUsers.adminBearer();

		create(admin, json(uniqueCode(), "  ", 10, "5.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.details[*].field").value(hasItem("name")));
		create(admin, json(uniqueCode(), "Negative", 10, "-0.01"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("price")));
		create(admin, json(uniqueCode(), "Zero minutes", 0, "5.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("durationMinutes")));
		create(admin, json("", "Blank code", 10, "5.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("code")));
		create(admin, json(uniqueCode(), "Too many decimals", 10, "5.123"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details[*].field").value(hasItem("price")));
	}

	@Test
	void returns409NamingTheCodeWhenCodeAlreadyExists() throws Exception {
		String admin = testUsers.adminBearer();
		String code = uniqueCode();
		create(admin, json(code, "First", 10, "5.00")).andExpect(status().isCreated());

		create(admin, json(code, "Second", 10, "6.00"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.message").value(containsString(code)));
	}

	@Test
	void updateChangesFieldsAndAllowsKeepingOwnCode() throws Exception {
		String admin = testUsers.adminBearer();
		ServiceItem item = saveItem("Old name");

		update(admin, item.getId(), json(item.getCode(), "New name", 45, "99.99"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("New name"))
				.andExpect(jsonPath("$.durationMinutes").value(45))
				.andExpect(jsonPath("$.price").value(99.99));

		String newCode = uniqueCode();
		update(admin, item.getId(), json(newCode, "New name", 45, "99.99"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value(newCode));
	}

	@Test
	void updateReturns409WhenCodeBelongsToAnotherServiceAnd404ForUnknownId() throws Exception {
		String admin = testUsers.adminBearer();
		ServiceItem first = saveItem("First");
		ServiceItem second = saveItem("Second");

		update(admin, first.getId(), json(second.getCode(), "Taken", 10, "1.00"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString(second.getCode())));
		update(admin, 999999999L, json(uniqueCode(), "Ghost", 10, "1.00")).andExpect(status().isNotFound());
		update(admin, first.getId(), json(first.getCode(), "", 10, "1.00")).andExpect(status().isBadRequest());
	}

	@Test
	void returns404WhenServiceDoesNotExist() throws Exception {
		mockMvc.perform(get(BASE + "/999999999").header(HttpHeaders.AUTHORIZATION, testUsers.adminBearer()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	@Test
	void adminDeletesServiceWith204AndItIsGone() throws Exception {
		String admin = testUsers.adminBearer();
		ServiceItem item = saveItem("Disposable");

		mockMvc.perform(delete(BASE + "/" + item.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNoContent());

		mockMvc.perform(get(BASE + "/" + item.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete(BASE + "/" + item.getId()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isNotFound());
		assertThat(serviceItemRepository.findById(item.getId())).isEmpty();
	}

	@Test
	void returns409WhenDeletingAServiceReferencedByAForeignKey() throws Exception {
		String admin = testUsers.adminBearer();
		ServiceItem item = saveItem("Referenced");
		String table = "tmp_ref_" + UUID.randomUUID().toString().replace("-", "");
		jdbcTemplate.execute("create table " + table + " (id bigint primary key, service_id bigint not null, "
				+ "constraint fk_" + table + " foreign key (service_id) references services(id))");
		try {
			jdbcTemplate.update("insert into " + table + " (id, service_id) values (1, ?)", item.getId());

			mockMvc.perform(delete(BASE + "/" + item.getId()).header(HttpHeaders.AUTHORIZATION, admin))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.status").value(409))
					.andExpect(jsonPath("$.message").value(containsString(item.getCode())));

			assertThat(serviceItemRepository.findById(item.getId())).isPresent();
		}
		finally {
			jdbcTemplate.execute("drop table " + table);
		}
	}

	@Test
	void listPaginatesAndFiltersByNameIgnoringCase() throws Exception {
		String admin = testUsers.adminBearer();
		String marker = "Zqx" + UUID.randomUUID().toString().substring(0, 6);
		saveItem("Alpha " + marker + " scan");
		saveItem("Beta " + marker.toUpperCase());
		saveItem("Unrelated " + UUID.randomUUID());

		mockMvc.perform(get(BASE).param("name", marker.toLowerCase()).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.page.totalElements").value(2))
				.andExpect(jsonPath("$.page.size").value(20));
		mockMvc.perform(get(BASE).param("name", marker).param("size", "1").param("page", "1")
				.header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.page.number").value(1))
				.andExpect(jsonPath("$.page.totalPages").value(2));
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isArray());
	}

	@Test
	void vetCanReadButGets403OnPostPutAndDelete() throws Exception {
		String vet = testUsers.vetBearer();
		ServiceItem item = saveItem("Vet read");

		mockMvc.perform(get(BASE + "/" + item.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(item.getId()));
		mockMvc.perform(get(BASE).header(HttpHeaders.AUTHORIZATION, vet)).andExpect(status().isOk());

		create(vet, json(uniqueCode(), "Nope", 10, "1.00")).andExpect(status().isForbidden());
		update(vet, item.getId(), json(item.getCode(), "Nope", 10, "1.00")).andExpect(status().isForbidden());
		mockMvc.perform(delete(BASE + "/" + item.getId()).header(HttpHeaders.AUTHORIZATION, vet))
				.andExpect(status().isForbidden());

		assertThat(serviceItemRepository.findById(item.getId())).isPresent();
	}

	@Test
	void returns401OnEveryServiceEndpointWithoutToken() throws Exception {
		String body = json(uniqueCode(), "Anon", 10, "1.00");

		mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		mockMvc.perform(put(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(BASE + "/1")).andExpect(status().isUnauthorized());
	}
}
