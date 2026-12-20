package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

import com.tomas.vetclinic.common.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A billable clinic service from the price list.
 */
@Entity
@Table(name = "services")
public class ServiceItem extends BaseEntity {

	@Column(nullable = false, unique = true, length = 50)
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
		update(code, name, durationMinutes, price);
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public int getDurationMinutes() {
		return durationMinutes;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public void update(String code, String name, int durationMinutes, BigDecimal price) {
		this.code = code;
		this.name = name;
		this.durationMinutes = durationMinutes;
		this.price = price;
	}
}
