package com.wfm.integrated.integration.inventory.dto;

import java.util.List;

/**
 * Wraps a resource search response: the page of resources plus the total match count read from the
 * {@code X-TOTAL-COUNT} response header.
 */
public record ResourceSearchResult(List<ResourceDto> resources, long totalCount) {}
