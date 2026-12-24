package com.tomas.vetclinic.search;

import java.util.List;

/** A matching owner together with a summary of all of their active pets. */
public record OwnerMatch(OwnerSummary owner, List<PetSummary> pets) {
}
