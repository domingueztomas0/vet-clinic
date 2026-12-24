package com.tomas.vetclinic.search;

/** A matching pet together with a summary of its owner. */
public record PetMatch(PetSummary pet, OwnerSummary owner) {
}
