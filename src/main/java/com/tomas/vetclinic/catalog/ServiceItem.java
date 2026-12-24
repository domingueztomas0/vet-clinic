package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A billable clinic service. Named {@code ServiceItem} to avoid clashing with Spring's {@code @Service}.
 */
@Entity
@Table(name = "services", indexes = @Index(name = "idx_services_name", columnList = "name"))
public class ServiceItem extends BaseEntity {

	@Column(nullable = false, unique = true)
	private String code;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private int durationMinutes;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal price;

	protected ServiceItem() {
	}

	public ServiceItem(String code, String name, int durationMinutes, BigDecimal price) {
		this.code = code;
		this.name = name;
		this.durationMinutes = durationMinutes;
		this.price = price;
	}

	public String getCode() {
		return code;
	}

	public void setCode(String code) {
		this.code = code;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public int getDurationMinutes() {
		return durationMinutes;
	}

	public void setDurationMinutes(int durationMinutes) {
		this.durationMinutes = durationMinutes;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public void setPrice(BigDecimal price) {
		this.price = price;
	}
}
