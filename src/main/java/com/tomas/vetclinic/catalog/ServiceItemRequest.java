package com.tomas.vetclinic.catalog;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ServiceItemRequest(
		@NotBlank @Size(max = 50) String code,
		@NotBlank @Size(max = 255) String name,
		@NotNull @Min(1) Integer durationMinutes,
		@NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal price) {
}
