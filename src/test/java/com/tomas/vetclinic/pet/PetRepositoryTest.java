package com.tomas.vetclinic.pet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.ThreadLocalRandom;

import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class PetRepositoryTest {

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private Owner saveOwner() {
		String phone = "+" + ThreadLocalRandom.current().nextLong(1_000_000_000_00L, 9_999_999_999_99L);
		return ownerRepository.saveAndFlush(new Owner("Repo Owner", phone, null));
	}

	@Test
	void savingTwoPetsWithTheSameChipViolatesTheUniqueConstraint() {
		Owner owner = saveOwner();
		String chip = PetControllerTest.uniqueChip();
		Pet first = new Pet(owner, "First", Species.DOG);
		first.setChipNumber(chip);
		petRepository.saveAndFlush(first);
		Pet second = new Pet(owner, "Second", Species.DOG);
		second.setChipNumber(chip);

		assertThatThrownBy(() -> petRepository.saveAndFlush(second))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void existsByChipNumberCountsSoftDeletedPetsAndExcludesTheGivenId() {
		Owner owner = saveOwner();
		String chip = PetControllerTest.uniqueChip();
		Pet pet = new Pet(owner, "Gone", Species.CAT);
		pet.setChipNumber(chip);
		pet.markDeleted();
		Pet saved = petRepository.saveAndFlush(pet);

		assertThat(petRepository.existsByChipNumber(chip)).isTrue();
		assertThat(petRepository.existsByChipNumberAndIdNot(chip, saved.getId())).isFalse();
		assertThat(petRepository.findByIdAndDeletedFalse(saved.getId())).isEmpty();
	}

	@Test
	void petsTableHasIndexesOnNameAndChipNumber() {
		assertThat(indexedColumns("IDX_PETS_NAME")).containsExactly("NAME");
		assertThat(indexedColumns("IDX_PETS_CHIP_NUMBER")).containsExactly("CHIP_NUMBER");
	}

	private java.util.List<String> indexedColumns(String indexName) {
		return jdbcTemplate.queryForList(
				"select upper(column_name) from information_schema.index_columns where upper(table_name) = 'PETS' "
						+ "and upper(index_name) = ? order by ordinal_position",
				String.class, indexName);
	}
}
