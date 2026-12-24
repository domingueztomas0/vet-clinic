package com.tomas.vetclinic.search;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SearchController {

	private final SearchService searchService;

	public SearchController(SearchService searchService) {
		this.searchService = searchService;
	}

	@GetMapping("/api/search")
	@PreAuthorize("hasAnyRole('ADMIN', 'VET')")
	public SearchResponse search(@RequestParam(required = false) String q,
			@RequestParam(required = false) String ownerName, @RequestParam(required = false) String phone,
			@RequestParam(required = false) String petName, @RequestParam(required = false) String chip) {
		return searchService.search(q, ownerName, phone, petName, chip);
	}
}
