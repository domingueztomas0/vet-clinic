package com.tomas.vetclinic.search;

import java.util.List;

public record SearchResponse(List<PetMatch> pets, List<OwnerMatch> owners) {
}
