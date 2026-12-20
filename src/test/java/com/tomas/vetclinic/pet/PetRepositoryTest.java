package com.tomas.vetclinic.pet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import com.tomas.vetclinic.owner.Owner;
import com.tomas.vetclinic.owner.OwnerRepository;
import com.tomas.vetclinic.support.IntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class PetRepositoryTest {

	@Autowired
	private PetRepository petRepository;

	@Autowired
	private OwnerRepository ownerRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void rejectsTwoPetsWithTheSameChipNumber() {
		Owner owner = ownerRepository.saveAndFlush(new Owner("Repo Owner", "+34222000111", null));
		petRepository.saveAndFlush(pet(owner, "A", "REPO-CHIP-1"));

		assertThatThrownBy(() -> petRepository.saveAndFlush(pet(owner, "B", "REPO-CHIP-1")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void allowsManyPetsWithNullChipNumber() {
		Owner owner = ownerRepository.saveAndFlush(new Owner("Repo Owner 2", "+34222000222", null));

		petRepository.saveAndFlush(pet(owner, "A", null));
		petRepository.saveAndFlush(pet(owner, "B", null));
	}

	@Test
	void nameAndChipNumberColumnsAreIndexed() {
		List<String> indexNames = jdbcTemplate.queryForList("""
				select i.INDEX_NAME from INFORMATION_SCHEMA.INDEXES i
				where upper(i.TABLE_NAME) = 'PETS'
				""", String.class);

		assertThat(indexNames).anyMatch(name -> name.equalsIgnoreCase("idx_pet_name"));
		assertThat(indexNames).anyMatch(name -> name.equalsIgnoreCase("idx_pet_chip_number"));

		List<String> indexedColumns = jdbcTemplate.queryForList("""
				select c.COLUMN_NAME from INFORMATION_SCHEMA.INDEX_COLUMNS c
				where upper(c.TABLE_NAME) = 'PETS'
				  and upper(c.INDEX_NAME) in ('IDX_PET_NAME', 'IDX_PET_CHIP_NUMBER')
				""", String.class);
		assertThat(indexedColumns).extracting(String::toUpperCase).contains("NAME", "CHIP_NUMBER");
	}

	private Pet pet(Owner owner, String name, String chip) {
		Pet pet = new Pet(owner);
		pet.update(name, Species.CAT, null, Sex.UNKNOWN, null, null, null, chip);
		return pet;
	}
}
