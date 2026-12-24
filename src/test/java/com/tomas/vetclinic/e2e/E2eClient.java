package com.tomas.vetclinic.e2e;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.jayway.jsonpath.JsonPath;
import com.tomas.vetclinic.appointment.AppointmentStatus;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Black-box helper for the end-to-end flows: every call is a real MockMvc request, and the body of every response is
 * kept so a flow can assert at the end that no response ever carried a password field. Every record the helper
 * creates has unique data (random phone, UUID-based names and codes).
 */
final class E2eClient {

	/** An owner with one pet, created through the API. */
	record Household(long ownerId, String ownerName, String phone, long petId, String petName, String chip,
			String token) {
	}

	/** A veterinarian created through the API. */
	record VetAccount(long id, String username, String password) {
	}

	private final MockMvc mockMvc;

	private final List<String> responseBodies = new ArrayList<>();

	E2eClient(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	// ---- raw calls -------------------------------------------------------------------------------------------

	ResultActions perform(MockHttpServletRequestBuilder request, String bearer, String body) throws Exception {
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, bearer);
		}
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		ResultActions result = mockMvc.perform(request);
		responseBodies.add(result.andReturn().getResponse().getContentAsString());
		return result;
	}

	ResultActions send(HttpMethod method, String url, String bearer, String body) throws Exception {
		return perform(MockMvcRequestBuilders.request(method, url), bearer, body);
	}

	ResultActions get(String url, String bearer) throws Exception {
		return send(HttpMethod.GET, url, bearer, null);
	}

	ResultActions search(String bearer, String parameter, String value) throws Exception {
		return perform(MockMvcRequestBuilders.get("/api/search").param(parameter, value), bearer, null);
	}

	/** The response bodies of every call made through this client. */
	List<String> responseBodies() {
		return List.copyOf(responseBodies);
	}

	// ---- reading responses -----------------------------------------------------------------------------------

	static String bodyOf(ResultActions result) throws Exception {
		return result.andReturn().getResponse().getContentAsString();
	}

	static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(bodyOf(result), "$.id")).longValue();
	}

	static <T> T read(ResultActions result, String path) throws Exception {
		return JsonPath.read(bodyOf(result), path);
	}

	// ---- unique data -----------------------------------------------------------------------------------------

	static String token() {
		return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
	}

	static String uniquePhone() {
		return String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L));
	}

	// ---- domain calls ----------------------------------------------------------------------------------------

	/** Logs in through the API and returns the {@code Bearer} header value. */
	String login(String username, String password) throws Exception {
		ResultActions result = send(HttpMethod.POST, "/api/auth/login", null,
				"{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
		result.andExpect(status().isOk());
		return "Bearer " + JsonPath.<String>read(bodyOf(result), "$.token");
	}

	Household createHousehold(String adminBearer) throws Exception {
		String t = token();
		String ownerName = "E2E Owner " + t;
		String phone = uniquePhone();
		ResultActions owner = send(HttpMethod.POST, "/api/owners", adminBearer, "{\"fullName\":\"" + ownerName
				+ "\",\"phone\":\"" + phone + "\",\"email\":\"e2e-" + t + "@example.com\"}");
		owner.andExpect(status().isCreated());
		long ownerId = idOf(owner);
		String petName = "E2E Pet " + t;
		String chip = "E2E-CHIP-" + t;
		ResultActions pet = send(HttpMethod.POST, "/api/owners/" + ownerId + "/pets", adminBearer,
				"{\"name\":\"" + petName + "\",\"species\":\"DOG\",\"breed\":\"Beagle\",\"chipNumber\":\"" + chip
						+ "\"}");
		pet.andExpect(status().isCreated());
		return new Household(ownerId, ownerName, phone, idOf(pet), petName, chip, t);
	}

	long createService(String adminBearer, String price) throws Exception {
		String t = token();
		ResultActions result = send(HttpMethod.POST, "/api/services", adminBearer, "{\"code\":\"E2E-SVC-" + t
				+ "\",\"name\":\"E2E Service " + t + "\",\"durationMinutes\":30,\"price\":" + price + "}");
		result.andExpect(status().isCreated());
		return idOf(result);
	}

	long createMedication(String adminBearer, String salePrice) throws Exception {
		String t = token();
		ResultActions result = send(HttpMethod.POST, "/api/medications", adminBearer, "{\"sku\":\"E2E-MED-" + t
				+ "\",\"name\":\"E2E Medication " + t + "\",\"dosageForm\":\"tablet\",\"purchasePrice\":1.00,"
				+ "\"salePrice\":" + salePrice + "}");
		result.andExpect(status().isCreated());
		return idOf(result);
	}

	/** Creates a vet through {@code POST /api/employees}; the password is the given one. */
	VetAccount createVetEmployee(String adminBearer, String password) throws Exception {
		String t = token();
		ResultActions result = send(HttpMethod.POST, "/api/employees", adminBearer,
				"{\"fullName\":\"E2E Vet " + t + "\",\"username\":\"e2e-vet-" + t + "\",\"password\":\"" + password
						+ "\",\"role\":\"VET\",\"specialization\":\"Surgeon\"}");
		result.andExpect(status().isCreated());
		return new VetAccount(idOf(result), "e2e-vet-" + t, password);
	}

	long book(String adminBearer, long petId, long vetId) throws Exception {
		ResultActions result = send(HttpMethod.POST, "/api/appointments", adminBearer, "{\"petId\":" + petId
				+ ",\"vetId\":" + vetId + ",\"dateTime\":\"2031-05-12T09:30:00\",\"complaint\":\"Limping since Monday\"}");
		result.andExpect(status().isCreated());
		return idOf(result);
	}

	ResultActions transition(String bearer, long appointmentId, AppointmentStatus target, String reason)
			throws Exception {
		String body = reason == null ? "{\"targetStatus\":\"" + target + "\"}"
				: "{\"targetStatus\":\"" + target + "\",\"reason\":\"" + reason + "\"}";
		return send(HttpMethod.POST, "/api/appointments/" + appointmentId + "/transitions", bearer, body);
	}

	ResultActions notes(String vetBearer, long appointmentId, String anamnesis, String diagnosis) throws Exception {
		return send(HttpMethod.PATCH, "/api/appointments/" + appointmentId + "/clinical-notes", vetBearer,
				"{\"anamnesis\":\"" + anamnesis + "\",\"diagnosis\":\"" + diagnosis + "\"}");
	}

	ResultActions addServiceItem(String vetBearer, long appointmentId, long serviceId, int quantity)
			throws Exception {
		return send(HttpMethod.POST, "/api/appointments/" + appointmentId + "/line-items", vetBearer,
				"{\"serviceId\":" + serviceId + ",\"quantity\":" + quantity + "}");
	}

	ResultActions addMedicationItem(String vetBearer, long appointmentId, long medicationId, int quantity)
			throws Exception {
		return send(HttpMethod.POST, "/api/appointments/" + appointmentId + "/line-items", vetBearer,
				"{\"medicationId\":" + medicationId + ",\"quantity\":" + quantity + "}");
	}

	ResultActions removeLineItem(String vetBearer, long appointmentId, long itemId) throws Exception {
		return send(HttpMethod.DELETE, "/api/appointments/" + appointmentId + "/line-items/" + itemId, vetBearer,
				null);
	}

	ResultActions addPrescription(String vetBearer, long appointmentId, long medicationId) throws Exception {
		return send(HttpMethod.POST, "/api/appointments/" + appointmentId + "/prescriptions", vetBearer,
				"{\"medicationId\":" + medicationId + ",\"dosage\":\"1 tablet\",\"frequency\":\"twice a day\","
						+ "\"courseDays\":7}");
	}

	ResultActions pay(String adminBearer, long appointmentId, String amount) throws Exception {
		return send(HttpMethod.POST, "/api/appointments/" + appointmentId + "/payments", adminBearer,
				"{\"amount\":" + amount + "}");
	}

	ResultActions deleteOwner(String adminBearer, long ownerId) throws Exception {
		return send(HttpMethod.DELETE, "/api/owners/" + ownerId, adminBearer, null);
	}

	/** The audit rows of an appointment, newest first, as returned by the API. */
	List<Map<String, Object>> auditRows(String adminBearer, long appointmentId, String extraQuery) throws Exception {
		ResultActions result = get("/api/audit-logs?entityType=APPOINTMENT&entityId=" + appointmentId + "&size=100"
				+ extraQuery, adminBearer);
		result.andExpect(status().isOk());
		return read(result, "$.content");
	}
}
