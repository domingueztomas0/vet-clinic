package com.tomas.vetclinic.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class OwnerRepositoryTest {

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void savingTwoOwnersWithTheSamePhoneViolatesTheUniqueConstraint() {
		String phone = OwnerControllerTest.uniquePhone();
		ownerRepository.saveAndFlush(new Owner("First", phone, null));

		assertThatThrownBy(() -> ownerRepository.saveAndFlush(new Owner("Second", phone, null)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void existsByPhoneCountsSoftDeletedOwners() {
		String phone = OwnerControllerTest.uniquePhone();
		Owner owner = new Owner("Gone", phone, null);
		owner.markDeleted();
		Owner saved = ownerRepository.saveAndFlush(owner);

		assertThat(ownerRepository.existsByPhone(phone)).isTrue();
		assertThat(ownerRepository.existsByPhoneAndIdNot(phone, saved.getId())).isFalse();
		assertThat(ownerRepository.findByIdAndDeletedFalse(saved.getId())).isEmpty();
	}

	@Test
	void ownersTableHasAnExplicitIndexOnPhone() {
		Integer count = jdbcTemplate.queryForObject(
				"select count(*) from information_schema.indexes where upper(table_name) = 'OWNERS' "
						+ "and upper(index_name) = 'IDX_OWNERS_PHONE'",
				Integer.class);

		assertThat(count).isGreaterThan(0);
	}
}
