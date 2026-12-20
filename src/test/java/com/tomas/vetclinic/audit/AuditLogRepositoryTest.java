package com.tomas.vetclinic.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.tomas.vetclinic.support.IntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class AuditLogRepositoryTest {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void entityTypeAndEntityIdAreIndexedTogether() {
		List<String> indexedColumns = jdbcTemplate.queryForList("""
				select c.COLUMN_NAME from INFORMATION_SCHEMA.INDEX_COLUMNS c
				where upper(c.TABLE_NAME) = 'AUDIT_LOGS' and upper(c.INDEX_NAME) = 'IDX_AUDIT_ENTITY'
				order by c.ORDINAL_POSITION
				""", String.class);

		assertThat(indexedColumns).extracting(String::toUpperCase).containsExactly("ENTITY_TYPE", "ENTITY_ID");
	}

	@Test
	void repositoryExposesNoUpdateOrDeleteOperations() {
		assertThat(AuditLogRepository.class.getMethods())
				.extracting(method -> method.getName())
				.noneMatch(name -> name.startsWith("delete") || name.equals("saveAll") || name.startsWith("update"));
	}
}
