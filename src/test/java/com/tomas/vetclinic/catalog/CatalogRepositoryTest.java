package com.tomas.vetclinic.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class CatalogRepositoryTest {

	@Autowired
	private ServiceItemRepository serviceItemRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void savingTwoServicesWithTheSameCodeViolatesTheUniqueConstraint() {
		String code = "SVC-" + UUID.randomUUID();
		serviceItemRepository.saveAndFlush(new ServiceItem(code, "First", 10, BigDecimal.ONE));

		assertThatThrownBy(
				() -> serviceItemRepository.saveAndFlush(new ServiceItem(code, "Second", 10, BigDecimal.ONE)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void savingTwoMedicationsWithTheSameSkuViolatesTheUniqueConstraint() {
		String sku = "MED-" + UUID.randomUUID();
		medicationRepository.saveAndFlush(new Medication(sku, "First", "TABLET", BigDecimal.ONE, BigDecimal.TEN));

		assertThatThrownBy(() -> medicationRepository
				.saveAndFlush(new Medication(sku, "Second", "TABLET", BigDecimal.ONE, BigDecimal.TEN)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void existsQueriesExcludeTheItemItself() {
		String code = "SVC-" + UUID.randomUUID();
		ServiceItem item = serviceItemRepository.saveAndFlush(new ServiceItem(code, "Own", 10, BigDecimal.ONE));
		String sku = "MED-" + UUID.randomUUID();
		Medication medication = medicationRepository
				.saveAndFlush(new Medication(sku, "Own", "TABLET", BigDecimal.ONE, BigDecimal.TEN));

		assertThat(serviceItemRepository.existsByCode(code)).isTrue();
		assertThat(serviceItemRepository.existsByCodeAndIdNot(code, item.getId())).isFalse();
		assertThat(medicationRepository.existsBySku(sku)).isTrue();
		assertThat(medicationRepository.existsBySkuAndIdNot(sku, medication.getId())).isFalse();
	}

	@Test
	void catalogTablesHaveExplicitIndexesOnName() {
		assertThat(indexCount("SERVICES", "IDX_SERVICES_NAME")).isGreaterThan(0);
		assertThat(indexCount("MEDICATIONS", "IDX_MEDICATIONS_NAME")).isGreaterThan(0);
	}

	private Integer indexCount(String table, String index) {
		return jdbcTemplate.queryForObject("select count(*) from information_schema.indexes where upper(table_name) = ? "
				+ "and upper(index_name) = ?", Integer.class, table, index);
	}
}
