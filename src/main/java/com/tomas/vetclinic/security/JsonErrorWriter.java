package com.tomas.vetclinic.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.tomas.vetclinic.common.ErrorResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes the shared error format from servlet filters, where the controller advice does not apply.
 */
@Component
class JsonErrorWriter {

	private final ObjectMapper objectMapper;

	JsonErrorWriter(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String message)
			throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		objectMapper.writeValue(response.getWriter(),
				ErrorResponse.of(status, message, request.getRequestURI()));
	}
}
