package com.tomas.vetclinic.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomas.vetclinic.support.IntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class SwaggerAccessIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void swaggerUiIsPublic() throws Exception {
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
	}

	@Test
	void apiDocsAreAvailableWithoutToken() throws Exception {
		mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
	}

	@Test
	void businessEndpointsStillRequireToken() throws Exception {
		mockMvc.perform(get("/api/owners")).andExpect(status().isUnauthorized());
	}
}
