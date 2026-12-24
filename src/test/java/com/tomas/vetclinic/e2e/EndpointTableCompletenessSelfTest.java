package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Plain JUnit self-test of the completeness check used by the authorization sweep (no Spring context). */
class EndpointTableCompletenessSelfTest {

	@Test
	void acceptsAMappingListThatEveryRowCovers() {
		Set<String> keys = EndpointTable.keys();

		assertThatCode(() -> EndpointTable.assertEveryMappedEndpointHasARow(keys, keys)).doesNotThrowAnyException();
	}

	@Test
	void ignoresTheNamesOfPathVariables() {
		List<String> mapped = List.of("GET /api/pets/{petId}/history", "DELETE /api/owners/{ownerId}");

		assertThatCode(() -> EndpointTable.assertEveryMappedEndpointHasARow(mapped, EndpointTable.keys()))
				.doesNotThrowAnyException();
	}

	@Test
	void failsAndNamesTheEndpointThatIsMissingFromTheTable() {
		List<String> mapped = new ArrayList<>(EndpointTable.keys());
		mapped.add("POST /api/appointments/{id}/reminders");

		assertThatThrownBy(() -> EndpointTable.assertEveryMappedEndpointHasARow(mapped, EndpointTable.keys()))
				.isInstanceOf(AssertionError.class)
				.hasMessageContaining("POST /api/appointments/{id}/reminders")
				.hasMessageNotContaining("GET /api/pets");
	}

	@Test
	void failsWhenTheSameEndpointIsMappedForAnotherHttpMethod() {
		List<String> mapped = new ArrayList<>(EndpointTable.keys());
		mapped.add("PUT /api/appointments/{id}");

		assertThatThrownBy(() -> EndpointTable.assertEveryMappedEndpointHasARow(mapped, EndpointTable.keys()))
				.isInstanceOf(AssertionError.class).hasMessageContaining("PUT /api/appointments/{id}");
	}

	@Test
	void reportsTableRowsThatNoMappingBacksAnyMore() {
		List<String> mapped = new ArrayList<>(EndpointTable.keys());
		mapped.remove("GET /api/search");

		assertThat(EndpointTable.rowsWithoutAMapping(mapped, EndpointTable.keys())).containsExactly("GET /api/search");
	}
}
