package com.tomas.vetclinic.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;

/**
 * Serializes every {@code Page} returned by a controller as
 * {@code { "content": [...], "page": { "size", "number", "totalElements", "totalPages" } }}.
 *
 * <p>
 * Enabling the Spring Data web support explicitly makes Spring Boot's own paging auto-configuration back off, so the
 * {@code spring.data.web.pageable.*} properties are no longer applied by Boot. The maximum page size is therefore
 * applied here.
 */
@Configuration(proxyBeanMethods = false)
@EnableSpringDataWebSupport(pageSerializationMode = PageSerializationMode.VIA_DTO)
public class WebConfig {

	@Bean
	PageableHandlerMethodArgumentResolverCustomizer maxPageSizeCustomizer(
			@Value("${spring.data.web.pageable.max-page-size:100}") int maxPageSize) {
		return resolver -> resolver.setMaxPageSize(maxPageSize);
	}
}
