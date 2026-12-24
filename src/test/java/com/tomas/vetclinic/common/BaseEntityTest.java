package com.tomas.vetclinic.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class BaseEntityTest {

	private static class SampleEntity extends BaseEntity {
	}

	@Test
	void setsCreatedAtOnFirstPersistAndKeepsItAfterwards() {
		SampleEntity entity = new SampleEntity();
		assertThat(entity.getCreatedAt()).isNull();

		entity.onCreate();
		Instant first = entity.getCreatedAt();
		entity.onCreate();

		assertThat(first).isNotNull();
		assertThat(entity.getCreatedAt()).isEqualTo(first);
		assertThat(entity.getId()).isNull();
	}
}
