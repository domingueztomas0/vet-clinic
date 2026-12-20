package com.tomas.vetclinic.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.tomas.vetclinic.support.IntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class OwnerRepositoryTest {

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void rejectsTwoOwnersWithTheSamePhone() {
		ownerRepository.saveAndFlush(new Owner("First", "+34111000111", null));

		assertThatThrownBy(() -> ownerRepository.saveAndFlush(new Owner("Second", "+34111000111", null)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void phoneColumnHasUniqueConstraintAndExplicitIndex() {
		List<String> indexNames = jdbcTemplate.queryForList("""
				select i.INDEX_NAME from INFORMATION_SCHEMA.INDEXES i
				where upper(i.TABLE_NAME) = 'OWNERS'
				""", String.class);
		assertThat(indexNames).anyMatch(name -> name.equalsIgnoreCase("idx_owner_phone"));

		Integer uniqueConstraints = jdbcTemplate.queryForObject("""
				select count(*) from INFORMATION_SCHEMA.TABLE_CONSTRAINTS
				where upper(TABLE_NAME) = 'OWNERS' and CONSTRAINT_TYPE = 'UNIQUE'
				""", Integer.class);
		assertThat(uniqueConstraints).isGreaterThanOrEqualTo(1);
	}
}
