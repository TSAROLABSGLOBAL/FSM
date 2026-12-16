package com.wfm.integrated.integration.inventory.dto;

import java.util.List;

/**
 * Response of {@code POST /resourceReservation/unreserveResources}: the ids that were released and
 * the total count. Unknown ids are silently skipped by the stub.
 */
public record UnreserveResponse(List<String> released, int count) {}
